package com.tomato.live.dispatch.service;

import com.tomato.live.auth.security.OwnershipGuard;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.ConflictException;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.common.util.IdGenerator;
import com.tomato.live.dispatch.dto.DispatchDtos;
import com.tomato.live.dispatch.entity.AssignmentStatus;
import com.tomato.live.dispatch.entity.OfferStatus;
import com.tomato.live.dispatch.entity.RiderAssignment;
import com.tomato.live.dispatch.entity.RiderOffer;
import com.tomato.live.dispatch.repository.RiderAssignmentRepository;
import com.tomato.live.dispatch.repository.RiderOfferRepository;
import com.tomato.live.order.entity.DeliveryTrackingEvent;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.repository.DeliveryTrackingEventRepository;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.repository.RiderRepository;
import com.tomato.live.tracking.dto.TrackingDtos;
import com.tomato.live.tracking.service.EtaService;
import com.tomato.live.tracking.service.TrackingEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Atomic offer lifecycle operations.
 *
 * Strict canonical lock order across ALL methods (zero deadlocks):
 *   1. orders (SELECT ... FOR UPDATE)
 *   2. rider_offers (conditional atomic UPDATE)
 *   3. riders (conditional atomic capacity UPDATE)
 */
@Service
public class OfferService {

    private static final Logger log = LoggerFactory.getLogger(OfferService.class);

    private final OrderRepository orderRepository;
    private final RiderOfferRepository offerRepository;
    private final RiderAssignmentRepository assignmentRepository;
    private final RiderRepository riderRepository;
    private final DeliveryTrackingEventRepository trackingEventRepository;
    private final OutboxWriter outboxWriter;
    private final DispatchLockService lockService;
    private final OwnershipGuard ownershipGuard;
    private final TrackingEventPublisher trackingPublisher;
    private final EtaService etaService;
    private final Clock clock;

    public OfferService(OrderRepository orderRepository,
                        RiderOfferRepository offerRepository,
                        RiderAssignmentRepository assignmentRepository,
                        RiderRepository riderRepository,
                        DeliveryTrackingEventRepository trackingEventRepository,
                        OutboxWriter outboxWriter,
                        DispatchLockService lockService,
                        OwnershipGuard ownershipGuard,
                        TrackingEventPublisher trackingPublisher,
                        EtaService etaService,
                        Clock clock) {
        this.orderRepository = orderRepository;
        this.offerRepository = offerRepository;
        this.assignmentRepository = assignmentRepository;
        this.riderRepository = riderRepository;
        this.trackingEventRepository = trackingEventRepository;
        this.outboxWriter = outboxWriter;
        this.lockService = lockService;
        this.ownershipGuard = ownershipGuard;
        this.trackingPublisher = trackingPublisher;
        this.etaService = etaService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DispatchDtos.RiderOffersResponse getActiveOffersForRider(UserPrincipal principal, String riderId) {
        ownershipGuard.requireRiderSelfOrAdmin(principal, riderId);
        Instant now = clock.instant();
        List<DispatchDtos.OfferItem> items = offerRepository
                .findActiveOffersForRider(riderId, OfferStatus.PENDING, now)
                .stream()
                .map(o -> new DispatchDtos.OfferItem(o.getId(), o.getOrder().getId()))
                .toList();
        return new DispatchDtos.RiderOffersResponse(items);
    }

    @Transactional
    public DispatchDtos.AcceptOfferResponse acceptOffer(UserPrincipal principal, String riderId, String offerId) {
        ownershipGuard.requireRiderSelfOrAdmin(principal, riderId);

        String orderId = offerRepository.findOrderIdByOfferId(offerId)
                .orElseThrow(() -> new ResourceNotFoundException("OFFER_NOT_FOUND", "Delivery offer not found"));

        // Lock #1: orders row
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));

        if (order.getStatus() != OrderStatus.READY) {
            throw new ConflictException("ORDER_NOT_READY", "Order is no longer READY for assignment");
        }
        if (order.getAssignedRider() != null) {
            throw new ConflictException("ORDER_ALREADY_ASSIGNED", "Order has already been assigned to another rider");
        }

        // Verify offer ownership before conditional update for accurate 403 error
        RiderOffer offerCheck = offerRepository.findById(offerId)
                .orElseThrow(() -> new ResourceNotFoundException("OFFER_NOT_FOUND", "Delivery offer not found"));
        if (!offerCheck.getRider().getId().equals(riderId)) {
            throw new ForbiddenException("FORBIDDEN_OFFER_ACCESS", "Offer does not belong to this rider");
        }

        Instant now = clock.instant();

        // Lock #2: atomic conditional PENDING & unexpired -> ACCEPTED
        int accepted = offerRepository.acceptIfPendingAndUnexpired(offerId, orderId, riderId, now);
        if (accepted != 1) {
            throw new ConflictException("OFFER_EXPIRED_OR_UNAVAILABLE",
                    "Offer is expired, already accepted, rejected, or cancelled");
        }

        // Lock #3: atomic capacity promotion (reserved_offers - 1, active_deliveries + 1)
        int promoted = riderRepository.promoteReservationToActive(riderId);
        if (promoted != 1) {
            // Rolls back offer acceptance automatically!
            throw new ConflictException("RIDER_CAPACITY_EXCEEDED",
                    "Rider cannot accept offer without violating delivery capacity");
        }

        // Re-load references safely after modifying queries cleared persistence context
        Order lockedOrder = orderRepository.findByIdForUpdate(orderId).orElseThrow();
        Rider rider = riderRepository.findById(riderId).orElseThrow();
        RiderOffer offer = offerRepository.findById(offerId).orElseThrow();

        // Protected by UNIQUE KEY uk_active_order_assignment (active_order_guard)
        RiderAssignment assignment = new RiderAssignment(
                IdGenerator.nextId(),
                lockedOrder,
                rider,
                offer,
                now
        );
        try {
            assignmentRepository.saveAndFlush(assignment);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("ORDER_ALREADY_ASSIGNED", "Order was assigned concurrently by another request");
        }

        lockedOrder.setAssignedRider(rider);
        orderRepository.saveAndFlush(lockedOrder);

        trackingEventRepository.save(new DeliveryTrackingEvent(
                lockedOrder,
                riderId,
                "ORDER_ASSIGNED",
                OrderStatus.READY.name(),
                OrderStatus.READY.name(),
                "{\"assignment_id\":\"" + assignment.getId() + "\",\"offer_id\":\"" + offerId + "\"}",
                now
        ));

        outboxWriter.recordEvent(
                "ORDER",
                orderId,
                "ORDER_ASSIGNED",
                "ORDER_ASSIGNED:" + orderId + ":" + assignment.getId(),
                Map.of(
                        "order_id", orderId,
                        "rider_id", riderId,
                        "assignment_id", assignment.getId(),
                        "assigned_at", now.toString()
                )
        );

        log.info("Order {} atomically assigned to rider {} via offer {} (assignment={})",
                orderId, riderId, offerId, assignment.getId());

        trackingPublisher.publish(new TrackingDtos.TrackingEvent(
                "assigned",
                orderId,
                OrderStatus.READY.name(),
                riderId,
                rider.getFullName(),
                null,
                null,
                etaService.progressPercent(OrderStatus.READY, true),
                now
        ));

        return new DispatchDtos.AcceptOfferResponse(
                assignment.getId(),
                offerId,
                orderId,
                riderId,
                AssignmentStatus.ASSIGNED.name(),
                now
        );
    }

    @Transactional
    public DispatchDtos.RejectOfferResponse rejectOffer(UserPrincipal principal, String riderId, String offerId) {
        ownershipGuard.requireRiderSelfOrAdmin(principal, riderId);

        String orderId = offerRepository.findOrderIdByOfferId(offerId)
                .orElseThrow(() -> new ResourceNotFoundException("OFFER_NOT_FOUND", "Delivery offer not found"));

        // Lock #1: orders row
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));

        RiderOffer offerCheck = offerRepository.findById(offerId)
                .orElseThrow(() -> new ResourceNotFoundException("OFFER_NOT_FOUND", "Delivery offer not found"));
        if (!offerCheck.getRider().getId().equals(riderId)) {
            throw new ForbiddenException("FORBIDDEN_OFFER_ACCESS", "Offer does not belong to this rider");
        }

        Instant now = clock.instant();
        // Lock #2: conditional reject
        int rejected = offerRepository.rejectIfPendingAndUnexpired(offerId, orderId, riderId, now);
        if (rejected != 1) {
            throw new ConflictException("OFFER_EXPIRED_OR_UNAVAILABLE", "Offer can no longer be rejected");
        }

        // Lock #3: release reserved slot
        riderRepository.releaseReservedOfferSlot(riderId);
        lockService.addRejectedRider(orderId, riderId);

        // If order still needs a rider, enqueue retry asynchronously via outbox
        if (order.getStatus() == OrderStatus.READY && order.getAssignedRider() == null) {
            outboxWriter.recordEvent(
                    "ORDER",
                    orderId,
                    "ORDER_DISPATCH_RETRY",
                    "ORDER_DISPATCH_RETRY:" + orderId + ":REJ:" + offerId,
                    Map.of("order_id", orderId, "reason", "OFFER_REJECTED", "rejected_rider_id", riderId)
            );
        }

        log.info("Offer {} for order {} rejected by rider {}; reservation released", offerId, orderId, riderId);
        return new DispatchDtos.RejectOfferResponse(offerId, orderId, OfferStatus.REJECTED.name());
    }

    /**
     * Atomically expires a PENDING offer past due, releases rider reservation,
     * and schedules next-rider dispatch via outbox. Safe under duplicate triggers.
     */
    @Transactional
    public boolean expireOffer(String offerId) {
        Optional<String> orderIdOpt = offerRepository.findOrderIdByOfferId(offerId);
        if (orderIdOpt.isEmpty()) {
            return false;
        }
        String orderId = orderIdOpt.get();

        // Lock #1: orders row (same order as acceptOffer -> deadlock-free!)
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null) {
            return false;
        }

        RiderOffer offerSnapshot = offerRepository.findById(offerId).orElse(null);
        if (offerSnapshot == null) {
            return false;
        }
        String riderId = offerSnapshot.getRider().getId();

        Instant now = clock.instant();
        // Lock #2: mutually exclusive with acceptOffer on the same row
        int expired = offerRepository.expireIfPendingAndPastDue(offerId, now);
        if (expired != 1) {
            return false;
        }

        // Lock #3: release temporary capacity reservation
        riderRepository.releaseReservedOfferSlot(riderId);
        lockService.addRejectedRider(orderId, riderId);

        Order lockedOrder = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (lockedOrder != null && lockedOrder.getStatus() == OrderStatus.READY && lockedOrder.getAssignedRider() == null) {
            outboxWriter.recordEvent(
                    "ORDER",
                    orderId,
                    "ORDER_DISPATCH_RETRY",
                    "ORDER_DISPATCH_RETRY:" + orderId + ":EXP:" + offerId,
                    Map.of("order_id", orderId, "reason", "OFFER_EXPIRED", "expired_rider_id", riderId)
            );
        }

        log.info("Expired offer {} for order {} (rider {}); reservation released", offerId, orderId, riderId);
        return true;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onOrderPickedUp(String orderId) {
        assignmentRepository.findActiveByOrderId(orderId).ifPresent(a -> {
            a.setStatus(AssignmentStatus.PICKED_UP);
            assignmentRepository.save(a);
        });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onOrderDelivered(String orderId, String riderId, Instant now) {
        assignmentRepository.findActiveByOrderId(orderId).ifPresent(a -> {
            a.setStatus(AssignmentStatus.COMPLETED);
            a.setCompletedAt(now);
            assignmentRepository.saveAndFlush(a);
        });
        if (riderId != null) {
            riderRepository.releaseActiveDeliverySlot(riderId);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onOrderCancelled(String orderId, String assignedRiderId, Instant now) {
        // Cancel any pending offer and release its reservation
        List<RiderOffer> pending = offerRepository.findByOrderIdAndStatus(orderId, OfferStatus.PENDING);
        for (RiderOffer offer : pending) {
            String rid = offer.getRider().getId();
            if (offerRepository.cancelIfPending(offer.getId(), now) == 1) {
                riderRepository.releaseReservedOfferSlot(rid);
            }
        }
        // Release active assignment if already assigned (before pickup)
        assignmentRepository.findActiveByOrderId(orderId).ifPresent(a -> {
            String rid = a.getRider().getId();
            a.setStatus(AssignmentStatus.RELEASED);
            a.setReleasedAt(now);
            assignmentRepository.saveAndFlush(a);
            riderRepository.releaseActiveDeliverySlot(rid);
        });
    }
}
