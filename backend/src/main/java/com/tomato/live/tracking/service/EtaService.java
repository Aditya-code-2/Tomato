package com.tomato.live.tracking.service;

import com.tomato.live.common.util.GeoUtils;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.tracking.dto.TrackingDtos;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/**
 * Honest ETA calculator.
 * Uses Haversine road-detour estimate, observed rider speed (or peak/off-peak fallback),
 * and remaining restaurant prep time. Never fabricates missing GPS or ETA.
 */
@Service
public class EtaService {

    private static final double ROAD_DETOUR_FACTOR = 1.35;
    private static final double MIN_SPEED_KMH = 8.0;
    private static final double MAX_SPEED_KMH = 45.0;
    private static final double PEAK_CITY_SPEED_KMH = 18.0;
    private static final double OFF_PEAK_CITY_SPEED_KMH = 24.0;

    private final Clock clock;

    public EtaService(Clock clock) {
        this.clock = clock;
    }

    public TrackingDtos.EtaView calculateEta(Order order,
                                             RedisGeoService.RiderPresenceSnapshot riderPresence,
                                             Double reportedSpeedKmh) {
        Instant now = clock.instant();
        OrderStatus status = order.getStatus();

        if (status == OrderStatus.DELIVERED) {
            return new TrackingDtos.EtaView(0, "DELIVERED", 0.0, null, now);
        }
        if (status == OrderStatus.CANCELLED) {
            return new TrackingDtos.EtaView(null, "CANCELLED", null, null, now);
        }

        double restLat = order.getRestaurant().getLat().doubleValue();
        double restLng = order.getRestaurant().getLng().doubleValue();
        double destLat = order.getDeliveryLat().doubleValue();
        double destLng = order.getDeliveryLng().doubleValue();
        double speedKmh = resolveEffectiveSpeedKmh(reportedSpeedKmh, now);

        double restToDestKm = GeoUtils.haversineKm(restLat, restLng, destLat, destLng) * ROAD_DETOUR_FACTOR;

        if (status == OrderStatus.PLACED || status == OrderStatus.ACCEPTED) {
            int remainingPrepSec = estimateRemainingPrepSeconds(order, now);
            int deliveryLegSec = (int) Math.round((restToDestKm / speedKmh) * 3600.0);
            int total = remainingPrepSec + deliveryLegSec;
            return new TrackingDtos.EtaView(total, "ESTIMATED_WITH_PREP", round2(restToDestKm), round1(speedKmh), now);
        }

        if (order.getAssignedRider() == null) {
            return new TrackingDtos.EtaView(null, "AWAITING_RIDER", round2(restToDestKm), null, now);
        }

        // Strict honesty: never invent a location or ETA if rider GPS is absent/stale (>60s)
        if (riderPresence == null || !riderPresence.fresh()) {
            return new TrackingDtos.EtaView(null, "UNAVAILABLE_NO_FRESH_GPS", null, null, now);
        }

        double totalDistanceKm;
        if (status == OrderStatus.PICKED_UP) {
            totalDistanceKm = GeoUtils.haversineKm(riderPresence.lat(), riderPresence.lng(), destLat, destLng) * ROAD_DETOUR_FACTOR;
        } else {
            // READY + assigned rider: rider -> restaurant -> customer + 2 min pickup buffer
            double riderToRestKm = GeoUtils.haversineKm(riderPresence.lat(), riderPresence.lng(), restLat, restLng) * ROAD_DETOUR_FACTOR;
            totalDistanceKm = riderToRestKm + restToDestKm;
        }

        int travelSec = (int) Math.round((totalDistanceKm / speedKmh) * 3600.0);
        int bufferSec = (status == OrderStatus.READY) ? 120 : 0;
        return new TrackingDtos.EtaView(Math.max(60, travelSec + bufferSec), "LIVE_GPS", round2(totalDistanceKm), round1(speedKmh), now);
    }

    public int progressPercent(OrderStatus status, boolean hasRider) {
        return switch (status) {
            case PLACED -> 10;
            case ACCEPTED -> 30;
            case READY -> hasRider ? 55 : 45;
            case PICKED_UP -> 80;
            case DELIVERED -> 100;
            case CANCELLED -> 0;
        };
    }

    private int estimateRemainingPrepSeconds(Order order, Instant now) {
        int totalPrepSec = Math.max(5, order.getRestaurant().getAvgPrepMinutes()) * 60;
        Instant base = order.getAcceptedAt() != null ? order.getAcceptedAt() : order.getCreatedAt();
        if (base == null) {
            return totalPrepSec;
        }
        long elapsedSec = Math.max(0, now.getEpochSecond() - base.getEpochSecond());
        return (int) Math.max(120, totalPrepSec - elapsedSec);
    }

    private double resolveEffectiveSpeedKmh(Double reportedSpeedKmh, Instant now) {
        if (reportedSpeedKmh != null && Double.isFinite(reportedSpeedKmh) && reportedSpeedKmh > 0.5) {
            return Math.max(MIN_SPEED_KMH, Math.min(MAX_SPEED_KMH, reportedSpeedKmh));
        }
        // Simple time-of-day city baseline (IST lunch/dinner peaks)
        int istHour = ZonedDateTime.ofInstant(now, ZoneOffset.ofHoursMinutes(5, 30)).getHour();
        boolean isPeak = (istHour >= 12 && istHour <= 14) || (istHour >= 19 && istHour <= 22);
        return isPeak ? PEAK_CITY_SPEED_KMH : OFF_PEAK_CITY_SPEED_KMH;
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
