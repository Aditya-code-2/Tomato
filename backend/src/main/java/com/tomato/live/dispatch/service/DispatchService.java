package com.tomato.live.dispatch.service;

import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.dispatch.config.RabbitMqDispatchConfig;
import com.tomato.live.dispatch.dto.DispatchDtos;
import com.tomato.live.dispatch.entity.OfferStatus;
import com.tomato.live.dispatch.entity.RiderOffer;
import com.tomato.live.dispatch.repository.RiderOfferRepository;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.repository.RiderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Core asynchronous dispatch engine.
 *
 * Concurrency guarantees:
 *  - Zero JVM synchronized blocks or in-memory locks.
 *  - Short Redis lease reduces contention, while MySQL ACID row locks +
 *    unique generated-column guard (uk_pending_order_offer) + conditional
 *    atomic capacity UPDATE enforce strict correctness across all instances.
 *  - Canonical lock order: orders -> riders -> rider_offers.
 */
@Service
public class DispatchService {

    private static final Logger log = LoggerFactory.getLogger(DispatchService.class);
    private static final List<Double> RADIUS_TIERS_KM = List.of(2.0, 4.0, 7.0, 10.0, 15.0);
    private static final int CANDIDATE_LIMIT = 30;
    private static final int MAX_DISPATCH_ATTEMPTS = 12;

    private final OrderRepository orderRepository;
    private final RiderRepository riderRepository;
    private final RiderOfferRepository offerRepository;
    private final RedisGeoService redisGeoService;
    private final DispatchLockService lockService;
    private final TomatoProperties properties;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final RabbitTemplate rabbitTemplate; // nullable when AMQP disabled in unit tests

    public DispatchService(OrderRepository orderRepository,
                           RiderRepository riderRepository,
                           RiderOfferRepository offerRepository,
                           RedisGeoService redisGeoService,
                           DispatchLockService lockService,
                           TomatoProperties properties,
                           Clock clock,
                           TransactionTemplate transactionTemplate,
                           @Autowired(required = false) RabbitTemplate rabbitTemplate) {
        this.orderRepository = orderRepository;
        this.riderRepository = riderRepository;
        this.offerRepository = offerRepository;
        this.redisGeoService = redisGeoService;
        this.lockService = lockService;
        this.properties = properties;
        this.clock = clock;
        this.transactionTemplate = transactionTemplate;
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * Dispatches one offer for a READY order (idempotent).
     * Returns the created RiderOffer if one was issued, or empty if already assigned / pending / no riders.
     */
    public Optional<RiderOffer> dispatchOrder(String orderId) {
        String lease = lockService.tryAcquireLease(orderId);
        if (lease == null) {
            log.debug("Dispatch lease already held by another worker for order {}", orderId);
            return Optional.empty();
        }
        try {
            Optional<RiderOffer> created = transactionTemplate.execute(status -> attemptOfferTransactional(orderId));
            if (created != null && created.isPresent()) {
                scheduleExpiryCheck(created.get());
                return created;
            }
            return Optional.empty();
        } catch (DataIntegrityViolationException ex) {
            // uk_pending_order_offer prevented duplicate active offer under race
            log.debug("Concurrent worker already created a PENDING offer for order {}", orderId);
            return Optional.empty();
        } finally {
            lockService.releaseLease(orderId, lease);
        }
    }

    private Optional<RiderOffer> attemptOfferTransactional(String orderId) {
        // 1. Canonical lock #1: lock order row
        Optional<Order> orderOpt = orderRepository.findByIdForUpdate(orderId);
        if (orderOpt.isEmpty()) {
            return Optional.empty();
        }
        Order order = orderOpt.get();

        if (order.getStatus() != OrderStatus.READY || order.getAssignedRider() != null) {
            return Optional.empty();
        }
        if (offerRepository.existsByOrderIdAndStatus(orderId, OfferStatus.PENDING)) {
            return Optional.empty();
        }

        double restLat = order.getRestaurant().getLat().doubleValue();
        double restLng = order.getRestaurant().getLng().doubleValue();
        int currentAttempts = order.getDispatchAttempts();

        // Exclude riders who already rejected/expired for this order
        Set<String> excludedRiders = new HashSet<>(lockService.getRejectedRiders(orderId));
        excludedRiders.addAll(offerRepository.findOfferedRiderIdsForOrder(orderId));

        // 2. Expanding radius GEO search in Redis
        for (double radiusKm : RADIUS_TIERS_KM) {
            List<RedisGeoService.NearbyRider> nearby = redisGeoService
                    .findNearbyFreshRiders(restLat, restLng, radiusKm, CANDIDATE_LIMIT);

            List<RedisGeoService.NearbyRider> eligible = nearby.stream()
                    .filter(n -> !excludedRiders.contains(n.riderId()))
                    .toList();
            if (eligible.isEmpty()) {
                continue;
            }

            // Batch-load all candidate riders in 1 query (eliminates N+1 per-rider SELECTs!)
            List<String> candidateIds = eligible.stream()
                    .map(RedisGeoService.NearbyRider::riderId)
                    .toList();
            Map<String, Rider> ridersById = riderRepository.findAllById(candidateIds).stream()
                    .collect(Collectors.toMap(Rider::getId, Function.identity()));

            List<RankedCandidate> ranked = eligible.stream()
                    .map(n -> scoreCandidate(n, ridersById.get(n.riderId()), radiusKm))
                    .filter(c -> c != null)
                    .sorted(Comparator.comparingDouble(RankedCandidate::score))
                    .toList();

            for (RankedCandidate candidate : ranked) {
                // 3. Canonical lock #2: atomic conditional capacity reservation in MySQL
                int reserved = riderRepository.reserveOfferSlot(candidate.riderId());
                if (reserved == 1) {
                    Instant now = clock.instant();
                    Instant expiresAt = now.plusSeconds(properties.dispatch().offerTtlSeconds());
                    int attempt = currentAttempts + 1;
                    int radiusM = (int) Math.round(radiusKm * 1000.0);

                    // Targeted UPDATE avoids detached-entity SELECT+merge after clearAutomatically=true
                    orderRepository.updateDispatchMetadata(orderId, attempt, radiusM);

                    Order orderRef = orderRepository.getReferenceById(orderId);
                    Rider riderRef = riderRepository.getReferenceById(candidate.riderId());

                    // 4. Protected by UNIQUE KEY uk_pending_order_offer
                    RiderOffer offer = new RiderOffer(
                            com.tomato.live.common.util.IdGenerator.nextId(),
                            orderRef,
                            riderRef,
                            BigDecimal.valueOf(candidate.distanceKm()).setScale(2, RoundingMode.HALF_UP),
                            BigDecimal.valueOf(candidate.score()).setScale(3, RoundingMode.HALF_UP),
                            attempt,
                            expiresAt,
                            now
                    );
                    offerRepository.saveAndFlush(offer);

                    log.info("Created offer {} for order {} -> rider {} (dist={}km, score={}, attempt={}, expires={})",
                            offer.getId(), orderId, candidate.riderId(),
                            offer.getDistanceKm(), offer.getRankScore(), attempt, expiresAt);
                    return Optional.of(offer);
                }
            }
        }

        // No eligible rider available across all radius tiers -> backoff retry
        int attempts = currentAttempts + 1;
        int maxRadiusM = (int) Math.round(RADIUS_TIERS_KM.get(RADIUS_TIERS_KM.size() - 1) * 1000.0);
        orderRepository.updateDispatchMetadata(orderId, attempts, maxRadiusM);

        if (attempts <= MAX_DISPATCH_ATTEMPTS) {
            scheduleRetry(orderId, attempts);
            log.info("No eligible riders for order {} (attempt {}/{}), scheduled retry",
                    orderId, attempts, MAX_DISPATCH_ATTEMPTS);
        } else {
            log.warn("Exhausted {} dispatch attempts for order {} (RIDER_UNAVAILABLE)", MAX_DISPATCH_ATTEMPTS, orderId);
        }
        return Optional.empty();
    }

    private RankedCandidate scoreCandidate(RedisGeoService.NearbyRider nearby, Rider rider, double maxRadiusKm) {
        if (rider == null) {
            return null;
        }
        int totalCommitted = rider.getActiveDeliveries() + rider.getReservedOffers();
        if (totalCommitted >= rider.getCapacity()) {
            return null;
        }
        double normDist = Math.min(1.0, nearby.distanceKm() / Math.max(0.1, maxRadiusKm));
        double activeRatio = (double) rider.getActiveDeliveries() / Math.max(1, rider.getCapacity());
        double reservedRatio = (double) rider.getReservedOffers() / Math.max(1, rider.getCapacity());
        double score = (0.55 * normDist) + (0.25 * activeRatio) + (0.20 * reservedRatio);
        return new RankedCandidate(rider.getId(), nearby.distanceKm(), score);
    }

    private void scheduleExpiryCheck(RiderOffer offer) {
        if (rabbitTemplate == null) {
            return;
        }
        try {
            rabbitTemplate.convertAndSend(
                    RabbitMqDispatchConfig.EXCHANGE,
                    RabbitMqDispatchConfig.RK_OFFER_EXPIRE_DELAY_30S,
                    new DispatchDtos.OfferExpiryMessage(offer.getId(), offer.getOrder().getId())
            );
        } catch (RuntimeException ex) {
            log.warn("Could not publish delayed expiry for offer {} (DB sweeper will catch it): {}",
                    offer.getId(), ex.getMessage());
        }
    }

    private void scheduleRetry(String orderId, int attempt) {
        if (rabbitTemplate == null) {
            return;
        }
        try {
            rabbitTemplate.convertAndSend(
                    RabbitMqDispatchConfig.EXCHANGE,
                    RabbitMqDispatchConfig.RK_RETRY_10S,
                    new DispatchDtos.DispatchMessage(orderId, "RETRY:" + orderId + ":" + attempt, attempt)
            );
        } catch (RuntimeException ex) {
            log.warn("Could not enqueue dispatch retry for order {}: {}", orderId, ex.getMessage());
        }
    }

    private record RankedCandidate(String riderId, double distanceKm, double score) {}
}
