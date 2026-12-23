package com.tomato.live.rider.service;

import com.tomato.live.config.redis.RedisGeoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically removes riders from Redis GEO who have not sent a GPS ping
 * within the configured stale window (60 seconds).
 */
@Component
public class RiderPresenceSweeper {

    private static final Logger log = LoggerFactory.getLogger(RiderPresenceSweeper.class);

    private final RedisGeoService redisGeoService;

    public RiderPresenceSweeper(RedisGeoService redisGeoService) {
        this.redisGeoService = redisGeoService;
    }

    @Scheduled(fixedDelayString = "${tomato.rider.sweep-interval-ms:15000}")
    public void sweepStaleRiders() {
        try {
            int evicted = redisGeoService.evictStaleRiders();
            if (evicted > 0) {
                log.info("Presence sweep evicted {} offline/silent riders", evicted);
            }
        } catch (RuntimeException ex) {
            log.warn("Rider presence sweep skipped due to Redis error: {}", ex.getMessage());
        }
    }
}
