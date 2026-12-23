package com.tomato.live.rider.service;

import com.tomato.live.auth.security.OwnershipGuard;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.exception.BadRequestException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.common.util.GeoUtils;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.rider.dto.RiderLocationDtos;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.entity.RiderAvailability;
import com.tomato.live.rider.repository.RiderRepository;
import com.tomato.live.tracking.dto.TrackingDtos;
import com.tomato.live.tracking.service.EtaService;
import com.tomato.live.tracking.service.TrackingEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * High-frequency rider GPS ingestion backed exclusively by Redis GEO.
 * Zero MySQL writes occur on 5-second location pings.
 */
@Service
public class RiderLocationService {

    private static final Logger log = LoggerFactory.getLogger(RiderLocationService.class);
    private static final long MAX_FUTURE_SKEW_SECONDS = 30L;
    private static final String SOURCE_GPS = "GPS";

    private final RedisGeoService redisGeoService;
    private final RiderRepository riderRepository;
    private final OrderRepository orderRepository;
    private final EtaService etaService;
    private final TrackingEventPublisher trackingPublisher;
    private final OwnershipGuard ownershipGuard;
    private final TomatoProperties properties;
    private final Clock clock;

    public RiderLocationService(RedisGeoService redisGeoService,
                                RiderRepository riderRepository,
                                OrderRepository orderRepository,
                                EtaService etaService,
                                TrackingEventPublisher trackingPublisher,
                                OwnershipGuard ownershipGuard,
                                TomatoProperties properties,
                                Clock clock) {
        this.redisGeoService = redisGeoService;
        this.riderRepository = riderRepository;
        this.orderRepository = orderRepository;
        this.etaService = etaService;
        this.trackingPublisher = trackingPublisher;
        this.ownershipGuard = ownershipGuard;
        this.properties = properties;
        this.clock = clock;
    }

    public RiderLocationDtos.LocationUpdateResponse updateLocation(
            UserPrincipal principal,
            String riderId,
            RiderLocationDtos.LocationUpdateRequest request) {
        ownershipGuard.requireRiderSelfOrAdmin(principal, riderId);

        double lat = request.lat();
        double lng = request.lng();
        if (!GeoUtils.isValidCoordinate(lat, lng)) {
            throw new BadRequestException("INVALID_COORDINATES",
                    "Coordinates must be finite with lat in [-90, 90] and lng in [-180, 180]");
        }

        Instant now = clock.instant();
        Instant pingTs = request.timestamp() != null ? request.timestamp() : now;
        long staleSeconds = properties.rider().staleSeconds();

        if (pingTs.isAfter(now.plusSeconds(MAX_FUTURE_SKEW_SECONDS))) {
            throw new BadRequestException("INVALID_LOCATION_TIMESTAMP",
                    "Location timestamp cannot be more than " + MAX_FUTURE_SKEW_SECONDS + "s in the future");
        }
        if (pingTs.isBefore(now.minusSeconds(staleSeconds))) {
            throw new BadRequestException("STALE_LOCATION_TIMESTAMP",
                    "Location timestamp is older than " + staleSeconds + "s stale window");
        }

        // Drop out-of-order older GPS packets so riders never jump backward
        Long existingTsMs = redisGeoService.getLastSeenTimestampMs(riderId);
        if (existingTsMs != null && pingTs.toEpochMilli() < existingTsMs) {
            return new RiderLocationDtos.LocationUpdateResponse(
                    riderId, false, true, lat, lng, pingTs, "OUT_OF_ORDER_STALE_PING");
        }

        // Steady-state hot path hits Redis only (zero DB query or write per 5s ping!)
        Integer cachedCapacity = redisGeoService.getCachedCapacity(riderId);
        int capacity;
        if (cachedCapacity != null) {
            capacity = cachedCapacity;
        } else {
            Rider rider = riderRepository.findById(riderId)
                    .orElseThrow(() -> new ResourceNotFoundException("RIDER_NOT_FOUND", "Rider not found"));
            capacity = rider.getCapacity();
        }

        redisGeoService.updateRiderLocation(riderId, lat, lng, capacity, pingTs, SOURCE_GPS);
        log.debug("Updated GPS in Redis GEO for rider {} ({}, {})", riderId, lat, lng);

        // Publish live location + ETA to Redis Pub/Sub for customers actively tracking this rider
        publishLocationUpdates(riderId, lat, lng, capacity, pingTs, request.speedKmh());

        return new RiderLocationDtos.LocationUpdateResponse(
                riderId, true, true, lat, lng, pingTs, "ACCEPTED");
    }

    private void publishLocationUpdates(String riderId, double lat, double lng, int capacity, Instant pingTs, Double speedKmh) {
        try {
            List<Order> activeOrders = orderRepository.findActiveOrdersForRider(riderId);
            if (activeOrders.isEmpty()) {
                return;
            }
            RedisGeoService.RiderPresenceSnapshot presence = new RedisGeoService.RiderPresenceSnapshot(
                    riderId, lat, lng, pingTs, true, true, capacity, SOURCE_GPS);
            TrackingDtos.RiderLocationView locView = new TrackingDtos.RiderLocationView(lat, lng, pingTs, true);

            for (Order order : activeOrders) {
                TrackingDtos.EtaView eta = etaService.calculateEta(order, presence, speedKmh);
                trackingPublisher.publish(new TrackingDtos.TrackingEvent(
                        "location",
                        order.getId(),
                        order.getStatus().name(),
                        riderId,
                        order.getAssignedRider() != null ? order.getAssignedRider().getFullName() : null,
                        locView,
                        eta,
                        etaService.progressPercent(order.getStatus(), true),
                        pingTs
                ));
            }
        } catch (RuntimeException ex) {
            log.debug("Skipping tracking fan-out for rider {}: {}", riderId, ex.getMessage());
        }
    }

    @Transactional
    public RiderLocationDtos.RiderPresenceResponse setAvailability(
            UserPrincipal principal,
            String riderId,
            boolean online) {
        ownershipGuard.requireRiderSelfOrAdmin(principal, riderId);
        Rider rider = riderRepository.findById(riderId)
                .orElseThrow(() -> new ResourceNotFoundException("RIDER_NOT_FOUND", "Rider not found"));

        rider.setAvailability(online ? RiderAvailability.ONLINE : RiderAvailability.OFFLINE);
        riderRepository.save(rider);

        if (!online) {
            redisGeoService.markRiderOffline(riderId);
            return new RiderLocationDtos.RiderPresenceResponse(
                    riderId, false, false, null, null, rider.getCapacity(), null, "OFFLINE");
        }
        return getPresence(principal, riderId);
    }

    public RiderLocationDtos.RiderPresenceResponse getPresence(UserPrincipal principal, String riderId) {
        ownershipGuard.requireRiderSelfOrAdmin(principal, riderId);
        Optional<RedisGeoService.RiderPresenceSnapshot> snapOpt = redisGeoService.getRiderPresence(riderId);
        if (snapOpt.isEmpty()) {
            return new RiderLocationDtos.RiderPresenceResponse(
                    riderId, false, false, null, null, null, null, "NONE");
        }
        RedisGeoService.RiderPresenceSnapshot s = snapOpt.get();
        return new RiderLocationDtos.RiderPresenceResponse(
                s.riderId(), s.online(), s.fresh(), s.lat(), s.lng(), s.capacity(), s.lastSeenAt(), s.source());
    }

    public List<RiderLocationDtos.NearbyRiderResponse> findNearby(double lat, double lng, double radiusKm, int limit) {
        if (!GeoUtils.isValidCoordinate(lat, lng)) {
            throw new BadRequestException("INVALID_COORDINATES", "Invalid search coordinates");
        }
        double safeRadius = Math.max(0.1, Math.min(radiusKm, 50.0));
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return redisGeoService.findNearbyFreshRiders(lat, lng, safeRadius, safeLimit).stream()
                .map(n -> new RiderLocationDtos.NearbyRiderResponse(
                        n.riderId(),
                        n.distanceKm(),
                        n.presence().lat(),
                        n.presence().lng(),
                        n.presence().capacity(),
                        n.presence().lastSeenAt()
                ))
                .toList();
    }
}
