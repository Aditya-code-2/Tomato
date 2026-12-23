package com.tomato.live.rider;

import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.OwnershipGuard;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.exception.BadRequestException;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.rider.dto.RiderLocationDtos;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.rider.repository.RiderRepository;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.rider.service.RiderLocationService;
import com.tomato.live.tracking.service.EtaService;
import com.tomato.live.tracking.service.TrackingEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RiderLocationServiceTest {

    @Mock private RedisGeoService redisGeoService;
    @Mock private RiderRepository riderRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private EtaService etaService;
    @Mock private TrackingEventPublisher trackingPublisher;

    private final Instant now = Instant.parse("2026-12-23T08:00:00Z");
    private RiderLocationService service;
    private final UserPrincipal rider1 = new UserPrincipal("u-1", "r-1", "r1@test.com", Role.RIDER);
    private final UserPrincipal rider2 = new UserPrincipal("u-2", "r-2", "r2@test.com", Role.RIDER);

    @BeforeEach
    void setUp() {
        TomatoProperties props = new TomatoProperties(
                new TomatoProperties.Jwt("12345678901234567890123456789012", "test", 15, 7),
                new TomatoProperties.Cors(List.of("*")),
                new TomatoProperties.RateLimit(false, 60, 300, 600),
                new TomatoProperties.Rider(60, 90, 2),
                new TomatoProperties.Dispatch(30),
                new TomatoProperties.Payment("test", 300),
                new TomatoProperties.Eval(true, "", 500, 40, 1200)
        );
        service = new RiderLocationService(redisGeoService, riderRepository, orderRepository, etaService, trackingPublisher, new OwnershipGuard(), props,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void steadyStatePingUsesRedisOnlyWithZeroDbCalls() {
        when(redisGeoService.getLastSeenTimestampMs("r-1")).thenReturn(now.minusSeconds(5).toEpochMilli());
        when(redisGeoService.getCachedCapacity("r-1")).thenReturn(2);

        RiderLocationDtos.LocationUpdateResponse resp = service.updateLocation(
                rider1, "r-1",
                new RiderLocationDtos.LocationUpdateRequest(28.6139, 77.2090, now, 22.0, 90.0));

        assertThat(resp.accepted()).isTrue();
        assertThat(resp.online()).isTrue();
        verify(redisGeoService).updateRiderLocation("r-1", 28.6139, 77.2090, 2, now, "GPS");
        verifyNoInteractions(riderRepository);
    }

    @Test
    void firstPingReadsCapacityOnceFromDbAndNeverWritesDb() {
        Rider r = mock(Rider.class);
        when(r.getCapacity()).thenReturn(3);
        when(redisGeoService.getLastSeenTimestampMs("r-1")).thenReturn(null);
        when(redisGeoService.getCachedCapacity("r-1")).thenReturn(null);
        when(riderRepository.findById("r-1")).thenReturn(Optional.of(r));

        RiderLocationDtos.LocationUpdateResponse resp = service.updateLocation(
                rider1, "r-1",
                new RiderLocationDtos.LocationUpdateRequest(28.6139, 77.2090, now, null, null));

        assertThat(resp.accepted()).isTrue();
        verify(redisGeoService).updateRiderLocation("r-1", 28.6139, 77.2090, 3, now, "GPS");
        verify(riderRepository, never()).save(r);
    }

    @Test
    void rejectsInvalidCoordinatesAndStaleOrFutureTimestamps() {
        assertThatThrownBy(() -> service.updateLocation(
                rider1, "r-1",
                new RiderLocationDtos.LocationUpdateRequest(95.0, 77.2090, now, null, null)))
                .isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> service.updateLocation(
                rider1, "r-1",
                new RiderLocationDtos.LocationUpdateRequest(28.6139, 185.0, now, null, null)))
                .isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> service.updateLocation(
                rider1, "r-1",
                new RiderLocationDtos.LocationUpdateRequest(28.6139, 77.2090, now.minusSeconds(61), null, null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("60s");

        assertThatThrownBy(() -> service.updateLocation(
                rider1, "r-1",
                new RiderLocationDtos.LocationUpdateRequest(28.6139, 77.2090, now.plusSeconds(35), null, null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("future");
    }

    @Test
    void dropsOutOfOrderOlderPingWithoutOverwriting() {
        when(redisGeoService.getLastSeenTimestampMs("r-1")).thenReturn(now.minusSeconds(5).toEpochMilli());

        RiderLocationDtos.LocationUpdateResponse resp = service.updateLocation(
                rider1, "r-1",
                new RiderLocationDtos.LocationUpdateRequest(28.6139, 77.2090, now.minusSeconds(15), null, null));

        assertThat(resp.accepted()).isFalse();
        assertThat(resp.reason()).isEqualTo("OUT_OF_ORDER_STALE_PING");
        verify(redisGeoService, never()).updateRiderLocation(eq("r-1"), eq(28.6139), eq(77.2090), eq(2), eq(now.minusSeconds(15)), eq("GPS"));
    }

    @Test
    void blocksRiderUpdatingAnotherRidersLocation() {
        assertThatThrownBy(() -> service.updateLocation(
                rider2, "r-1",
                new RiderLocationDtos.LocationUpdateRequest(28.6139, 77.2090, now, null, null)))
                .isInstanceOf(ForbiddenException.class);
    }
}
