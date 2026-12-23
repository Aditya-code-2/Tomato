package com.tomato.live.support.service;

import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.tracking.dto.TrackingDtos;
import com.tomato.live.tracking.service.EtaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Strictly read-only, allowlisted backend tools invoked for AI customer support.
 * Ownership is ALWAYS verified in Java before exposing any order data to the LLM.
 * No arbitrary SQL or mutating operations are permitted.
 */
@Service
public class SupportToolExecutor {

    private final OrderRepository orderRepository;
    private final RedisGeoService redisGeoService;
    private final EtaService etaService;
    private final DelayClassifier delayClassifier;

    public SupportToolExecutor(OrderRepository orderRepository,
                               RedisGeoService redisGeoService,
                               EtaService etaService,
                               DelayClassifier delayClassifier) {
        this.orderRepository = orderRepository;
        this.redisGeoService = redisGeoService;
        this.etaService = etaService;
        this.delayClassifier = delayClassifier;
    }

    @Transactional(readOnly = true)
    public Order loadAuthorizedOrder(UserPrincipal principal, String orderId) {
        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));
        if (principal.role() != Role.ADMIN
                && !(principal.role() == Role.CUSTOMER && order.getCustomer().getId().equals(principal.actorId()))) {
            throw new ForbiddenException("FORBIDDEN_SUPPORT_ACCESS",
                    "You can only ask support about your own orders");
        }
        return order;
    }

    public Map<String, Object> getOrderDetails(Order order) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("order_id", order.getId());
        out.put("restaurant_name", order.getRestaurant().getName());
        out.put("total_amount", order.getTotalAmount());
        out.put("currency", order.getCurrency());
        out.put("item_count", order.getItems().size());
        out.put("payment_status", order.getPaymentStatus().name());
        out.put("delivery_address", order.getDeliveryAddress());
        out.put("created_at", order.getCreatedAt() != null ? order.getCreatedAt().toString() : null);
        return out;
    }

    public Map<String, Object> getOrderStatus(Order order) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("order_id", order.getId());
        out.put("status", order.getStatus().name());
        out.put("payment_status", order.getPaymentStatus().name());
        out.put("rider_assigned", order.getAssignedRider() != null);
        if (order.getAssignedRider() != null) {
            out.put("rider_name", order.getAssignedRider().getFullName());
        }
        out.put("accepted_at", order.getAcceptedAt() != null ? order.getAcceptedAt().toString() : null);
        out.put("ready_at", order.getReadyAt() != null ? order.getReadyAt().toString() : null);
        out.put("picked_up_at", order.getPickedUpAt() != null ? order.getPickedUpAt().toString() : null);
        out.put("delivered_at", order.getDeliveredAt() != null ? order.getDeliveredAt().toString() : null);
        return out;
    }

    public Map<String, Object> getRiderLocation(Order order, RedisGeoService.RiderPresenceSnapshot presence) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (order.getAssignedRider() == null) {
            out.put("available", false);
            out.put("reason", "NO_RIDER_ASSIGNED");
            return out;
        }
        if (presence == null || !presence.fresh()) {
            out.put("available", false);
            out.put("reason", "GPS_UNAVAILABLE_OR_STALE");
            return out;
        }
        out.put("available", true);
        out.put("lat", presence.lat());
        out.put("lng", presence.lng());
        out.put("last_seen_at", presence.lastSeenAt().toString());
        return out;
    }

    public Map<String, Object> calculateETA(Order order, RedisGeoService.RiderPresenceSnapshot presence) {
        TrackingDtos.EtaView eta = etaService.calculateEta(order, presence, null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("eta_seconds", eta.etaSeconds());
        out.put("eta_minutes", eta.etaSeconds() != null ? Math.max(1, Math.round(eta.etaSeconds() / 60.0)) : null);
        out.put("eta_status", eta.etaStatus());
        out.put("distance_km", eta.distanceKm());
        return out;
    }

    public DelayClassifier.DelayClassification classifyDelay(Order order, RedisGeoService.RiderPresenceSnapshot presence) {
        return delayClassifier.classify(order, presence);
    }
}
