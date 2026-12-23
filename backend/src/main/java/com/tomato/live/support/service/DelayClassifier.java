package com.tomato.live.support.service;

import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.support.entity.DelayCategory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Classifies order delays deterministically using real database timestamps and GPS freshness.
 */
@Component
public class DelayClassifier {

    private final Clock clock;

    public DelayClassifier(Clock clock) {
        this.clock = clock;
    }

    public DelayClassification classify(Order order, RedisGeoService.RiderPresenceSnapshot riderPresence) {
        Instant now = clock.instant();
        OrderStatus status = order.getStatus();

        if (status == OrderStatus.DELIVERED || status == OrderStatus.CANCELLED) {
            return new DelayClassification(DelayCategory.NONE, "Order is already " + status.name() + ".");
        }

        if (order.getPaymentStatus() == PaymentStatus.FAILED) {
            return new DelayClassification(DelayCategory.PAYMENT, "Payment failed and must be retried before acceptance.");
        }
        if (order.getPaymentStatus() == PaymentStatus.PENDING && order.getCreatedAt() != null
                && Duration.between(order.getCreatedAt(), now).toMinutes() >= 5) {
            return new DelayClassification(DelayCategory.PAYMENT, "Payment confirmation is still pending for over 5 minutes.");
        }

        if (status == OrderStatus.ACCEPTED) {
            Instant base = order.getAcceptedAt() != null ? order.getAcceptedAt() : order.getCreatedAt();
            long expectedPrepMin = Math.max(5, order.getRestaurant().getAvgPrepMinutes()) + 5;
            if (base != null && Duration.between(base, now).toMinutes() >= expectedPrepMin) {
                long elapsed = Duration.between(base, now).toMinutes();
                return new DelayClassification(DelayCategory.RESTAURANT,
                        "Restaurant preparation has taken " + elapsed + " min (expected ~"
                                + order.getRestaurant().getAvgPrepMinutes() + " min).");
            }
        }

        if (status == OrderStatus.READY && order.getAssignedRider() == null) {
            long readyMinutes = order.getReadyAt() != null ? Duration.between(order.getReadyAt(), now).toMinutes() : 0;
            if (readyMinutes >= 2 || order.getDispatchAttempts() >= 3) {
                return new DelayClassification(DelayCategory.RIDER_UNAVAILABLE,
                        "Order is READY, but no nearby rider is currently available (attempts="
                                + order.getDispatchAttempts() + ", waiting=" + readyMinutes + " min).");
            }
        }

        if ((status == OrderStatus.READY || status == OrderStatus.PICKED_UP)
                && order.getAssignedRider() != null
                && (riderPresence == null || !riderPresence.fresh())) {
            return new DelayClassification(DelayCategory.TECHNICAL,
                    "Rider is assigned, but live GPS telemetry is currently unavailable or stale (>60s).");
        }

        if (status == OrderStatus.PICKED_UP && order.getPickedUpAt() != null) {
            long inTransitMin = Duration.between(order.getPickedUpAt(), now).toMinutes();
            if (inTransitMin >= 25) {
                return new DelayClassification(DelayCategory.TRAFFIC,
                        "Order has been in transit for " + inTransitMin + " min, likely slowed by traffic conditions.");
            }
        }

        return new DelayClassification(DelayCategory.NONE, "Order is progressing normally.");
    }

    public record DelayClassification(DelayCategory category, String reason) {}
}
