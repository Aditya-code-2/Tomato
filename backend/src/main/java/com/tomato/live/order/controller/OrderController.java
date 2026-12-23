package com.tomato.live.order.controller;

import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.order.dto.OrderDtos;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders", description = "Order creation, idempotency, state machine transitions, and lookup")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Create a new order (supports Idempotency-Key header)")
    public ResponseEntity<OrderDtos.OrderResponse> createOrder(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody OrderDtos.CreateOrderRequest request) {
        OrderDtos.OrderResponse created = orderService.createOrder(principal, request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/{id}/status")
    @Operation(summary = "Transition order status according to the backend-enforced state machine")
    public ResponseEntity<OrderDtos.OrderResponse> updateStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @Valid @RequestBody OrderDtos.UpdateOrderStatusRequest request) {
        return ResponseEntity.ok(orderService.updateStatus(principal, id, request));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get order details (ownership verified)")
    public ResponseEntity<OrderDtos.OrderResponse> getOrder(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id) {
        return ResponseEntity.ok(orderService.getOrder(principal, id));
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Get order details along with status transition history")
    public ResponseEntity<OrderDtos.OrderDetailResponse> getOrderHistory(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id) {
        return ResponseEntity.ok(orderService.getOrderWithHistory(principal, id));
    }

    @GetMapping
    @Operation(summary = "List orders visible to the authenticated user (paginated)")
    public ResponseEntity<Page<OrderDtos.OrderResponse>> listOrders(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) OrderStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(orderService.listOrders(principal, status, pageable));
    }
}
