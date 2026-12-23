package com.tomato.live.dispatch.service;

import com.tomato.live.config.redis.RedisKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Coordinates best-effort Redis dispatch lease (contention damper only — NEVER sole source of truth)
 * and rider rejection cooldown sets across instances.
 */
@Service
public class DispatchLockService {

    private static final Logger log = LoggerFactory.getLogger(DispatchLockService.class);
    private static final Duration LOCK_TTL = Duration.ofSeconds(15);
    private static final Duration REJECTION_COOLDOWN_TTL = Duration.ofMinutes(10);

    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end",
            Long.class
    );

    private final StringRedisTemplate redis;

    public DispatchLockService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Attempts to acquire a short distributed lease for an order.
     * Returns lock token if acquired, null if another worker holds it,
     * or a synthetic token if Redis is unavailable (DB constraints remain authoritative).
     */
    public String tryAcquireLease(String orderId) {
        String token = UUID.randomUUID().toString();
        try {
            Boolean acquired = redis.opsForValue().setIfAbsent(RedisKeys.dispatchLock(orderId), token, LOCK_TTL);
            return Boolean.TRUE.equals(acquired) ? token : null;
        } catch (RuntimeException ex) {
            log.warn("Redis lease unavailable for order {}, relying on MySQL locks: {}", orderId, ex.getMessage());
            return "FALLBACK:" + token;
        }
    }

    public void releaseLease(String orderId, String token) {
        if (token == null || token.startsWith("FALLBACK:")) {
            return;
        }
        try {
            redis.execute(RELEASE_SCRIPT, List.of(RedisKeys.dispatchLock(orderId)), token);
        } catch (RuntimeException ex) {
            log.debug("Failed to release Redis lease for order {}: {}", orderId, ex.getMessage());
        }
    }

    public void addRejectedRider(String orderId, String riderId) {
        try {
            String key = RedisKeys.dispatchRejected(orderId);
            redis.opsForSet().add(key, riderId);
            redis.expire(key, REJECTION_COOLDOWN_TTL);
        } catch (RuntimeException ex) {
            log.debug("Redis rejection cooldown write failed for order {}: {}", orderId, ex.getMessage());
        }
    }

    public Set<String> getRejectedRiders(String orderId) {
        try {
            Set<String> members = redis.opsForSet().members(RedisKeys.dispatchRejected(orderId));
            return members != null ? members : Set.of();
        } catch (RuntimeException ex) {
            return Set.of();
        }
    }
}
