package com.tomato.live.config.redis;

import com.tomato.live.common.config.TomatoProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisGeoServiceTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private GeoOperations<String, String> geoOps;
    @Mock
    private HashOperations<String, Object, Object> hashOps;
    @Mock
    private ZSetOperations<String, String> zSetOps;

    private final Instant now = Instant.parse("2026-12-23T06:00:00Z");
    private RedisGeoService service;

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
        service = new RedisGeoService(redis, props, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void updateRiderLocationWritesGeoMetaTtlAndLastSeen() {
        when(redis.opsForGeo()).thenReturn(geoOps);
        when(redis.opsForHash()).thenReturn(hashOps);
        when(redis.opsForZSet()).thenReturn(zSetOps);

        service.updateRiderLocation("rider-1", 28.6139, 77.2090, 2, now, "EVAL_SEED");

        // Redis Point uses (lng, lat) order
        verify(geoOps).add(eq(RedisKeys.RIDERS_GEO), eq(new Point(77.2090, 28.6139)), eq("rider-1"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> metaCaptor = ArgumentCaptor.forClass(Map.class);
        verify(hashOps).putAll(eq(RedisKeys.riderMeta("rider-1")), metaCaptor.capture());
        assertThat(metaCaptor.getValue())
                .containsEntry("online", "true")
                .containsEntry("cap", "2")
                .containsEntry("source", "EVAL_SEED")
                .containsEntry("ts", String.valueOf(now.toEpochMilli()));

        verify(redis).expire(eq(RedisKeys.riderMeta("rider-1")), eq(Duration.ofSeconds(90)));
        verify(zSetOps).add(eq(RedisKeys.RIDERS_LAST_SEEN), eq("rider-1"), eq((double) now.toEpochMilli()));
    }

    @Test
    void staleLocationRuleEnforces60SecondBoundary() {
        assertThat(service.isFresh(now.minusSeconds(59).toEpochMilli())).isTrue();
        assertThat(service.isFresh(now.minusSeconds(60).toEpochMilli())).isTrue();
        assertThat(service.isFresh(now.minusSeconds(61).toEpochMilli())).isFalse();
        assertThat(service.isFresh(now.plusSeconds(35).toEpochMilli())).isFalse();
    }
}
