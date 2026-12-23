package com.tomato.live.tracking.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.config.redis.RedisKeys;
import com.tomato.live.tracking.dto.TrackingDtos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Publishes ephemeral real-time tracking updates to Redis Pub/Sub so any
 * horizontally scaled Tracking Gateway pod holding the customer's SSE stream receives them.
 */
@Service
public class TrackingEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(TrackingEventPublisher.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public TrackingEventPublisher(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public void publish(TrackingDtos.TrackingEvent event) {
        try {
            String json = objectMapper.writeValueAsString(event);
            redis.convertAndSend(RedisKeys.trackingChannel(event.orderId()), json);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize tracking event for order {}: {}", event.orderId(), ex.getMessage());
        } catch (RuntimeException ex) {
            // Never fail core order/GPS API if Redis Pub/Sub blips
            log.debug("Redis Pub/Sub publish skipped for order {}: {}", event.orderId(), ex.getMessage());
        }
    }
}
