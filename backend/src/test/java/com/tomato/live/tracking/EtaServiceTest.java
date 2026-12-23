package com.tomato.live.tracking;

import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.restaurant.entity.Restaurant;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.tracking.dto.TrackingDtos;
import com.tomato.live.tracking.service.EtaService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EtaServiceTest {

    private final Instant now = Instant.parse("2026-12-23T14:00:00Z"); // 19:30 IST (peak)
    private final EtaService etaService = new EtaService(Clock.fixed(now, ZoneOffset.UTC));

    private Order mockOrder(OrderStatus status, boolean hasRider) {
        Restaurant rest = mock(Restaurant.class);
        when(rest.getLat()).thenReturn(new BigDecimal("28.6139"));
        when(rest.getLng()).thenReturn(new BigDecimal("77.2090"));
        when(rest.getAvgPrepMinutes()).thenReturn(15);

        Order order = mock(Order.class);
        when(order.getStatus()).thenReturn(status);
        when(order.getRestaurant()).thenReturn(rest);
        when(order.getDeliveryLat()).thenReturn(new BigDecimal("28.6300"));
        when(order.getDeliveryLng()).thenReturn(new BigDecimal("77.2200"));
        when(order.getAssignedRider()).thenReturn(hasRider ? mock(Rider.class) : null);
        return order;
    }

    @Test
    void returnsHonestUnavailableWhenRiderGpsMissingOrStale() {
        Order order = mockOrder(OrderStatus.PICKED_UP, true);

        TrackingDtos.EtaView missing = etaService.calculateEta(order, null, null);
        assertThat(missing.etaSeconds()).isNull();
        assertThat(missing.etaStatus()).isEqualTo("UNAVAILABLE_NO_FRESH_GPS");

        RedisGeoService.RiderPresenceSnapshot stale = new RedisGeoService.RiderPresenceSnapshot(
                "r-1", 28.615, 77.210, now.minusSeconds(120), false, false, 2, "GPS");
        TrackingDtos.EtaView staleEta = etaService.calculateEta(order, stale, null);
        assertThat(staleEta.etaSeconds()).isNull();
        assertThat(staleEta.etaStatus()).isEqualTo("UNAVAILABLE_NO_FRESH_GPS");
    }

    @Test
    void computesLiveEtaFromFreshRiderGps() {
        Order order = mockOrder(OrderStatus.PICKED_UP, true);
        RedisGeoService.RiderPresenceSnapshot fresh = new RedisGeoService.RiderPresenceSnapshot(
                "r-1", 28.615, 77.210, now.minusSeconds(3), true, true, 2, "GPS");

        TrackingDtos.EtaView eta = etaService.calculateEta(order, fresh, 20.0);
        assertThat(eta.etaStatus()).isEqualTo("LIVE_GPS");
        assertThat(eta.etaSeconds()).isGreaterThan(60);
        assertThat(eta.distanceKm()).isPositive();
        assertThat(eta.speedKmh()).isEqualTo(20.0);
    }

    @Test
    void awaitingRiderAndDeliveredStatesAccurate() {
        assertThat(etaService.calculateEta(mockOrder(OrderStatus.READY, false), null, null).etaStatus())
                .isEqualTo("AWAITING_RIDER");
        TrackingDtos.EtaView delivered = etaService.calculateEta(mockOrder(OrderStatus.DELIVERED, true), null, null);
        assertThat(delivered.etaSeconds()).isEqualTo(0);
        assertThat(delivered.etaStatus()).isEqualTo("DELIVERED");
    }
}
