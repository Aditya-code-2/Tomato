package com.tomato.live.admin.controller;

import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.dispatch.entity.OutboxStatus;
import com.tomato.live.dispatch.repository.OutboxEventRepository;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.support.entity.DelayCategory;
import com.tomato.live.support.service.DelayClassifier;
import com.tomato.live.tracking.service.SseConnectionHub;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Operations", description = "Operations overview, delayed order monitoring, and fleet health")
public class AdminController {

    private final OrderRepository orderRepository;
    private final OutboxEventRepository outboxRepository;
    private final RedisGeoService redisGeoService;
    private final SseConnectionHub sseConnectionHub;
    private final DelayClassifier delayClassifier;

    public AdminController(OrderRepository orderRepository,
                           OutboxEventRepository outboxRepository,
                           RedisGeoService redisGeoService,
                           SseConnectionHub sseConnectionHub,
                           DelayClassifier delayClassifier) {
        this.orderRepository = orderRepository;
        this.outboxRepository = outboxRepository;
        this.redisGeoService = redisGeoService;
        this.sseConnectionHub = sseConnectionHub;
        this.delayClassifier = delayClassifier;
    }

    @GetMapping("/overview")
    @Transactional(readOnly = true)
    @Operation(summary = "Return platform operational metrics snapshot")
    public ResponseEntity<Map<String, Object>> overview() {
        List<Order> recent = orderRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 200)).getContent();
        Map<OrderStatus, Long> counts = new EnumMap<>(OrderStatus.class);
        for (OrderStatus s : OrderStatus.values()) {
            counts.put(s, 0L);
        }
        int delayedCount = 0;
        for (Order o : recent) {
            counts.merge(o.getStatus(), 1L, Long::sum);
            RedisGeoService.RiderPresenceSnapshot pres = o.getAssignedRider() != null
                    ? safePresence(o.getAssignedRider().getId())
                    : null;
            if (delayClassifier.classify(o, pres).category() != DelayCategory.NONE) {
                delayedCount++;
            }
        }

        long onlineRiders = 0L;
        try {
            onlineRiders = redisGeoService.countActiveGeoRiders();
        } catch (RuntimeException ignored) {}

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("orders_by_status", counts);
        body.put("delayed_orders_count", delayedCount);
        body.put("online_geo_riders", onlineRiders);
        body.put("pending_outbox_events", outboxRepository.countByStatus(OutboxStatus.PENDING));
        body.put("failed_outbox_events", outboxRepository.countByStatus(OutboxStatus.FAILED));
        body.put("active_sse_connections", sseConnectionHub.activeConnectionCount());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/delayed-orders")
    @Transactional(readOnly = true)
    @Operation(summary = "List currently delayed active orders with delay classification")
    public ResponseEntity<List<Map<String, Object>>> delayedOrders() {
        List<Order> recent = orderRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 200)).getContent();
        List<Map<String, Object>> delayed = new ArrayList<>();
        for (Order o : recent) {
            RedisGeoService.RiderPresenceSnapshot pres = o.getAssignedRider() != null
                    ? safePresence(o.getAssignedRider().getId())
                    : null;
            DelayClassifier.DelayClassification dc = delayClassifier.classify(o, pres);
            if (dc.category() != DelayCategory.NONE) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("order_id", o.getId());
                item.put("status", o.getStatus().name());
                item.put("payment_status", o.getPaymentStatus().name());
                item.put("delay_category", dc.category().name());
                item.put("reason", dc.reason());
                item.put("dispatch_attempts", o.getDispatchAttempts());
                item.put("assigned_rider_id", o.getAssignedRider() != null ? o.getAssignedRider().getId() : null);
                delayed.add(item);
            }
        }
        return ResponseEntity.ok(delayed);
    }

    private RedisGeoService.RiderPresenceSnapshot safePresence(String riderId) {
        try {
            return redisGeoService.getRiderPresence(riderId).orElse(null);
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
