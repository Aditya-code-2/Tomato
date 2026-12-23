package com.tomato.live.order;

import com.tomato.live.auth.entity.Role;
import com.tomato.live.common.exception.ConflictException;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import com.tomato.live.order.service.OrderStateMachine;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderStateMachineTest {

    private final OrderStateMachine machine = new OrderStateMachine();

    @Test
    void fullHappyPathTransitionsAllowed() {
        assertThatCode(() -> machine.validateTransition(OrderStatus.PLACED, OrderStatus.ACCEPTED, PaymentStatus.SUCCEEDED, Role.RESTAURANT))
                .doesNotThrowAnyException();
        assertThatCode(() -> machine.validateTransition(OrderStatus.ACCEPTED, OrderStatus.READY, PaymentStatus.SUCCEEDED, Role.RESTAURANT))
                .doesNotThrowAnyException();
        assertThatCode(() -> machine.validateTransition(OrderStatus.READY, OrderStatus.PICKED_UP, PaymentStatus.SUCCEEDED, Role.RIDER))
                .doesNotThrowAnyException();
        assertThatCode(() -> machine.validateTransition(OrderStatus.PICKED_UP, OrderStatus.DELIVERED, PaymentStatus.SUCCEEDED, Role.RIDER))
                .doesNotThrowAnyException();
    }

    @Test
    void acceptBeforePaymentRejected() {
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.PLACED, OrderStatus.ACCEPTED, PaymentStatus.PENDING, Role.RESTAURANT))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Payment must succeed");
    }

    @Test
    void illegalTransitionsRejected() {
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.PLACED, OrderStatus.READY, PaymentStatus.SUCCEEDED, Role.RESTAURANT))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.PLACED, OrderStatus.DELIVERED, PaymentStatus.SUCCEEDED, Role.ADMIN))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.READY, OrderStatus.ACCEPTED, PaymentStatus.SUCCEEDED, Role.RESTAURANT))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.DELIVERED, OrderStatus.CANCELLED, PaymentStatus.SUCCEEDED, Role.ADMIN))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.CANCELLED, OrderStatus.ACCEPTED, PaymentStatus.SUCCEEDED, Role.ADMIN))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void roleRestrictionsEnforced() {
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.PLACED, OrderStatus.ACCEPTED, PaymentStatus.SUCCEEDED, Role.CUSTOMER))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.ACCEPTED, OrderStatus.READY, PaymentStatus.SUCCEEDED, Role.RIDER))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.READY, OrderStatus.PICKED_UP, PaymentStatus.SUCCEEDED, Role.RESTAURANT))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> machine.validateTransition(OrderStatus.READY, OrderStatus.CANCELLED, PaymentStatus.SUCCEEDED, Role.CUSTOMER))
                .isInstanceOf(ForbiddenException.class);
        assertThatCode(() -> machine.validateTransition(OrderStatus.PLACED, OrderStatus.CANCELLED, PaymentStatus.PENDING, Role.CUSTOMER))
                .doesNotThrowAnyException();
        assertThatCode(() -> machine.validateTransition(OrderStatus.READY, OrderStatus.CANCELLED, PaymentStatus.SUCCEEDED, Role.ADMIN))
                .doesNotThrowAnyException();
    }
}
