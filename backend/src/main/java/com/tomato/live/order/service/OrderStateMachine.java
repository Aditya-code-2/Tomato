package com.tomato.live.order.service;

import com.tomato.live.auth.entity.Role;
import com.tomato.live.common.exception.ConflictException;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Strict backend-enforced order lifecycle state machine:
 *   PLACED -> ACCEPTED -> READY -> PICKED_UP -> DELIVERED
 * Plus explicitly governed cancellations.
 */
@Component
public class OrderStateMachine {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_TRANSITIONS = new EnumMap<>(OrderStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(OrderStatus.PLACED, EnumSet.of(OrderStatus.ACCEPTED, OrderStatus.CANCELLED));
        ALLOWED_TRANSITIONS.put(OrderStatus.ACCEPTED, EnumSet.of(OrderStatus.READY, OrderStatus.CANCELLED));
        ALLOWED_TRANSITIONS.put(OrderStatus.READY, EnumSet.of(OrderStatus.PICKED_UP, OrderStatus.CANCELLED));
        ALLOWED_TRANSITIONS.put(OrderStatus.PICKED_UP, EnumSet.of(OrderStatus.DELIVERED));
        ALLOWED_TRANSITIONS.put(OrderStatus.DELIVERED, EnumSet.noneOf(OrderStatus.class));
        ALLOWED_TRANSITIONS.put(OrderStatus.CANCELLED, EnumSet.noneOf(OrderStatus.class));
    }

    public void validateTransition(OrderStatus from,
                                   OrderStatus to,
                                   PaymentStatus paymentStatus,
                                   Role actorRole) {
        // Check actor role permission first so unauthorized callers cannot probe order state.
        validateActorPermission(from, to, actorRole);

        Set<OrderStatus> nextAllowed = ALLOWED_TRANSITIONS.getOrDefault(from, Set.of());
        if (!nextAllowed.contains(to)) {
            throw new ConflictException(
                    "INVALID_STATE_TRANSITION",
                    "Illegal order state transition: " + from + " -> " + to
            );
        }

        // Payment MUST succeed before an order can become ACCEPTED
        if (to == OrderStatus.ACCEPTED && paymentStatus != PaymentStatus.SUCCEEDED) {
            throw new ConflictException(
                    "PAYMENT_REQUIRED",
                    "Payment must succeed before an order can transition to ACCEPTED"
            );
        }
    }

    private void validateActorPermission(OrderStatus from, OrderStatus to, Role actorRole) {
        if (actorRole == Role.ADMIN) {
            return;
        }
        boolean allowed = switch (to) {
            case ACCEPTED, READY -> actorRole == Role.RESTAURANT;
            case PICKED_UP, DELIVERED -> actorRole == Role.RIDER;
            case CANCELLED -> switch (from) {
                case PLACED -> actorRole == Role.CUSTOMER || actorRole == Role.RESTAURANT;
                case ACCEPTED -> actorRole == Role.RESTAURANT;
                default -> false; // READY/PICKED_UP cancellation is ADMIN only
            };
            case PLACED -> false;
        };

        if (!allowed) {
            throw new ForbiddenException(
                    "FORBIDDEN_STATUS_TRANSITION",
                    "Role " + actorRole + " is not permitted to transition order from " + from + " to " + to
            );
        }
    }
}
