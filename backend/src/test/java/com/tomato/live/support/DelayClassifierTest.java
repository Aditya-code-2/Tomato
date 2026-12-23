package com.tomato.live.support;

import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.restaurant.entity.Restaurant;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.support.entity.DelayCategory;
import com.tomato.live.support.service.DelayClassifier;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DelayClassifierTest {

    private final Instant now = Instant.parse("2026-12-23T14:00:00Z");
    private final DelayClassifier classifier = new DelayClassifier(Clock.fixed(now, ZoneOffset.UTC));

    private Order mockOrder(OrderStatus status, PaymentStatus paymentStatus) {
        Restaurant rest = mock(Restaurant.class);
        when(rest.getAvgPrepMinutes()).thenReturn(15);
        Order o = mock(Order.class);
        when(o.getStatus()).thenReturn(status);
        when(o.getPaymentStatus()).thenReturn(paymentStatus);
        when(o.getRestaurant()).thenReturn(rest);
        return o;
    }

    @Test
    void classifiesPaymentRestaurantRiderTrafficAndTechnicalDelays() {
        Order payFail = mockOrder(OrderStatus.PLACED, PaymentStatus.FAILED);
        assertThat(classifier.classify(payFail, null).category()).isEqualTo(DelayCategory.PAYMENT);

        Order restDelay = mockOrder(OrderStatus.ACCEPTED, PaymentStatus.SUCCEEDED);
        when(restDelay.getAcceptedAt()).thenReturn(now.minusSeconds(25 * 60));
        assertThat(classifier.classify(restDelay, null).category()).isEqualTo(DelayCategory.RESTAURANT);

        Order noRider = mockOrder(OrderStatus.READY, PaymentStatus.SUCCEEDED);
        when(noRider.getReadyAt()).thenReturn(now.minusSeconds(5 * 60));
        when(noRider.getAssignedRider()).thenReturn(null);
        assertThat(classifier.classify(noRider, null).category()).isEqualTo(DelayCategory.RIDER_UNAVAILABLE);

        Order staleGps = mockOrder(OrderStatus.PICKED_UP, PaymentStatus.SUCCEEDED);
        when(staleGps.getAssignedRider()).thenReturn(mock(Rider.class));
        RedisGeoService.RiderPresenceSnapshot stale = new RedisGeoService.RiderPresenceSnapshot(
                "r-1", 28.6, 77.2, now.minusSeconds(90), false, false, 2, "GPS");
        assertThat(classifier.classify(staleGps, stale).category()).isEqualTo(DelayCategory.TECHNICAL);

        Order traffic = mockOrder(OrderStatus.PICKED_UP, PaymentStatus.SUCCEEDED);
        when(traffic.getAssignedRider()).thenReturn(mock(Rider.class));
        when(traffic.getPickedUpAt()).thenReturn(now.minusSeconds(35 * 60));
        RedisGeoService.RiderPresenceSnapshot fresh = new RedisGeoService.RiderPresenceSnapshot(
                "r-1", 28.6, 77.2, now.minusSeconds(5), true, true, 2, "GPS");
        assertThat(classifier.classify(traffic, fresh).category()).isEqualTo(DelayCategory.TRAFFIC);
    }
}
