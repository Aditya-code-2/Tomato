package com.tomato.live.tracking.service;

import com.tomato.live.config.redis.RedisKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages active SSE connections on this gateway instance with reference-counted
 * Redis Pub/Sub channel subscriptions (subscribes only for orders currently tracked here).
 */
@Component
public class SseConnectionHub {

    private static final Logger log = LoggerFactory.getLogger(SseConnectionHub.class);
    private static final long SSE_TIMEOUT_MS = 30L * 60L * 1000L; // 30 minutes

    private final RedisMessageListenerContainer listenerContainer;
    private final ConcurrentHashMap<String, CopyOnWriteArrayList<SseEmitter>> emittersByOrder = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, MessageListener> listenersByOrder = new ConcurrentHashMap<>();

    public SseConnectionHub(RedisMessageListenerContainer listenerContainer) {
        this.listenerContainer = listenerContainer;
    }

    public SseEmitter register(String orderId) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        emittersByOrder.computeIfAbsent(orderId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        ensureSubscribed(orderId);

        Runnable cleanup = () -> unregister(orderId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());
        return emitter;
    }

    public void sendEvent(SseEmitter emitter, String eventName, Object payload) throws IOException {
        emitter.send(SseEmitter.event().name(eventName).data(payload));
    }

    public void broadcastRaw(String orderId, String jsonPayload) {
        List<SseEmitter> list = emittersByOrder.get(orderId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("tracking").data(jsonPayload));
            } catch (IOException | IllegalStateException ex) {
                unregister(orderId, emitter);
            }
        }
    }

    @Scheduled(fixedDelayString = "${tomato.tracking.heartbeat-ms:15000}")
    public void sendHeartbeats() {
        for (Map.Entry<String, CopyOnWriteArrayList<SseEmitter>> entry : emittersByOrder.entrySet()) {
            String orderId = entry.getKey();
            for (SseEmitter emitter : entry.getValue()) {
                try {
                    emitter.send(SseEmitter.event().comment("keepalive"));
                } catch (IOException | IllegalStateException ex) {
                    unregister(orderId, emitter);
                }
            }
        }
    }

    private void ensureSubscribed(String orderId) {
        listenersByOrder.computeIfAbsent(orderId, id -> {
            MessageListener listener = (Message message, byte[] pattern) -> {
                String json = new String(message.getBody(), StandardCharsets.UTF_8);
                broadcastRaw(id, json);
            };
            try {
                listenerContainer.addMessageListener(listener, new ChannelTopic(RedisKeys.trackingChannel(id)));
                log.debug("Subscribed to Redis tracking channel for order {}", id);
            } catch (RuntimeException ex) {
                log.warn("Could not subscribe to Redis channel for order {}: {}", id, ex.getMessage());
            }
            return listener;
        });
    }

    private void unregister(String orderId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByOrder.get(orderId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emittersByOrder.remove(orderId, list);
                MessageListener listener = listenersByOrder.remove(orderId);
                if (listener != null) {
                    try {
                        listenerContainer.removeMessageListener(listener, new ChannelTopic(RedisKeys.trackingChannel(orderId)));
                        log.debug("Unsubscribed from Redis tracking channel for order {}", orderId);
                    } catch (RuntimeException ex) {
                        log.debug("Failed to unsubscribe from Redis channel for order {}: {}", orderId, ex.getMessage());
                    }
                }
            }
        }
    }

    public int activeConnectionCount() {
        return emittersByOrder.values().stream().mapToInt(List::size).sum();
    }
}
