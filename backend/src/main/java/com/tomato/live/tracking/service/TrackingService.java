package com.tomato.live.tracking.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.common.exception.UnauthorizedException;
import com.tomato.live.config.redis.RedisGeoService;
import com.tomato.live.config.redis.RedisKeys;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.rider.entity.Rider;
import com.tomato.live.tracking.dto.TrackingDtos;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

@Service
public class TrackingService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long TICKET_TTL_SECONDS = 30L;

    private final OrderRepository orderRepository;
    private final RedisGeoService redisGeoService;
    private final EtaService etaService;
    private final SseConnectionHub sseConnectionHub;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public TrackingService(OrderRepository orderRepository,
                           RedisGeoService redisGeoService,
                           EtaService etaService,
                           SseConnectionHub sseConnectionHub,
                           StringRedisTemplate redis,
                           ObjectMapper objectMapper,
                           Clock clock) {
        this.orderRepository = orderRepository;
        this.redisGeoService = redisGeoService;
        this.etaService = etaService;
        this.sseConnectionHub = sseConnectionHub;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TrackingDtos.TrackingSnapshot getSnapshot(UserPrincipal principal, String orderId) {
        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));
        enforceTrackAccess(principal, order);
        return buildSnapshot(order, null);
    }

    @Transactional(readOnly = true)
    public TrackingDtos.SseTicketResponse issueSseTicket(UserPrincipal principal, String orderId) {
        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));
        enforceTrackAccess(principal, order);

        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        try {
            String value = objectMapper.writeValueAsString(Map.of(
                    "orderId", orderId,
                    "actorId", principal.actorId(),
                    "role", principal.role().name(),
                    "userId", principal.userId()
            ));
            redis.opsForValue().set(RedisKeys.sseTicket(ticket), value, Duration.ofSeconds(TICKET_TTL_SECONDS));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to mint SSE ticket", ex);
        }
        return new TrackingDtos.SseTicketResponse(ticket, TICKET_TTL_SECONDS);
    }

    public SseEmitter openStream(UserPrincipal principal, String orderId, String ticket) {
        UserPrincipal effectivePrincipal = principal != null ? principal : consumeTicket(ticket, orderId);
        TrackingDtos.TrackingSnapshot snapshot = getSnapshot(effectivePrincipal, orderId);

        SseEmitter emitter = sseConnectionHub.register(orderId);
        try {
            sseConnectionHub.sendEvent(emitter, "snapshot", snapshot);
        } catch (IOException ex) {
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    public TrackingDtos.TrackingSnapshot buildSnapshot(Order order, Double reportedSpeedKmh) {
        Rider rider = order.getAssignedRider();
        TrackingDtos.RiderInfoView riderInfo = null;
        TrackingDtos.RiderLocationView locationView = null;
        RedisGeoService.RiderPresenceSnapshot presence = null;

        if (rider != null) {
            riderInfo = new TrackingDtos.RiderInfoView(
                    rider.getId(),
                    rider.getFullName(),
                    rider.getActiveDeliveries(),
                    rider.getCapacity()
            );
            presence = redisGeoService.getRiderPresence(rider.getId()).orElse(null);
            if (presence != null && presence.fresh()) {
                locationView = new TrackingDtos.RiderLocationView(
                        presence.lat(),
                        presence.lng(),
                        presence.lastSeenAt(),
                        true
                );
            }
        }

        TrackingDtos.EtaView eta = etaService.calculateEta(order, presence, reportedSpeedKmh);
        int progress = etaService.progressPercent(order.getStatus(), rider != null);

        return new TrackingDtos.TrackingSnapshot(
                order.getId(),
                order.getStatus().name(),
                order.getPaymentStatus().name(),
                order.getRestaurant().getId(),
                order.getRestaurant().getName(),
                order.getRestaurant().getLat(),
                order.getRestaurant().getLng(),
                order.getDeliveryLat(),
                order.getDeliveryLng(),
                riderInfo,
                locationView,
                eta,
                progress,
                clock.instant()
        );
    }

    private UserPrincipal consumeTicket(String ticket, String expectedOrderId) {
        if (ticket == null || ticket.isBlank()) {
            throw new UnauthorizedException("UNAUTHORIZED", "Provide Authorization header or valid SSE ticket");
        }
        String key = RedisKeys.sseTicket(ticket.trim());
        String raw = redis.opsForValue().getAndDelete(key);
        if (raw == null) {
            throw new UnauthorizedException("INVALID_SSE_TICKET", "SSE ticket is invalid or expired");
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, String> claims = objectMapper.readValue(raw, Map.class);
            if (!expectedOrderId.equals(claims.get("orderId"))) {
                throw new ForbiddenException("FORBIDDEN_SSE_TICKET", "SSE ticket does not match order");
            }
            return new UserPrincipal(
                    claims.get("userId"),
                    claims.get("actorId"),
                    "sse-ticket",
                    Role.valueOf(claims.get("role"))
            );
        } catch (UnauthorizedException | ForbiddenException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new UnauthorizedException("INVALID_SSE_TICKET", "Malformed SSE ticket");
        }
    }

    private void enforceTrackAccess(UserPrincipal principal, Order order) {
        if (principal.role() == Role.ADMIN) {
            return;
        }
        boolean allowed = switch (principal.role()) {
            case CUSTOMER -> order.getCustomer().getId().equals(principal.actorId());
            case RESTAURANT -> order.getRestaurant().getId().equals(principal.actorId());
            case RIDER -> order.getAssignedRider() != null
                    && order.getAssignedRider().getId().equals(principal.actorId());
            case ADMIN -> true;
        };
        if (!allowed) {
            throw new ForbiddenException("FORBIDDEN_TRACK_ACCESS", "You do not have permission to track this order");
        }
    }
}
