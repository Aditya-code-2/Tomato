package com.tomato.live.eval.controller;

import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.exception.ForbiddenException;
import com.tomato.live.common.exception.ResourceNotFoundException;
import com.tomato.live.order.entity.Order;
import com.tomato.live.order.repository.OrderRepository;
import com.tomato.live.payment.dto.PaymentDtos;
import com.tomato.live.payment.service.PaymentService;
import com.tomato.live.payment.service.WebhookSignatureVerifier;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;

/**
 * Dev/eval-only helper that signs and invokes the REAL HMAC-SHA256 payment webhook
 * server-side so the frontend demo can complete checkout without exposing webhook secrets.
 * Disabled in production when EVAL_HOOKS_ENABLED=false.
 */
@RestController
@RequestMapping("/api/eval")
@ConditionalOnProperty(prefix = "tomato.eval", name = "enabled", havingValue = "true")
@Tag(name = "Evaluation Hooks", description = "Feature-flagged automated evaluation endpoints")
public class EvalMockPaymentController {

    private final OrderRepository orderRepository;
    private final PaymentService paymentService;
    private final WebhookSignatureVerifier signatureVerifier;
    private final TomatoProperties properties;
    private final Clock clock;

    public EvalMockPaymentController(OrderRepository orderRepository,
                                     PaymentService paymentService,
                                     WebhookSignatureVerifier signatureVerifier,
                                     TomatoProperties properties,
                                     Clock clock) {
        this.orderRepository = orderRepository;
        this.paymentService = paymentService;
        this.signatureVerifier = signatureVerifier;
        this.properties = properties;
        this.clock = clock;
    }

    @PostMapping("/mock-pay")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'ADMIN')")
    @Operation(summary = "Simulate a signed payment.succeeded webhook server-side (eval/dev only)")
    public ResponseEntity<PaymentDtos.WebhookAckResponse> mockPay(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody PaymentDtos.MockPayRequest request) {
        Order order = orderRepository.findByIdWithDetails(request.orderId())
                .orElseThrow(() -> new ResourceNotFoundException("ORDER_NOT_FOUND", "Order not found"));

        if (principal.role() != com.tomato.live.auth.entity.Role.ADMIN
                && !order.getCustomer().getId().equals(principal.actorId())) {
            throw new ForbiddenException("FORBIDDEN_PAYMENT_ACCESS", "Cannot pay for another customer's order");
        }

        String eventId = "pay_demo_" + UUID.randomUUID().toString().substring(0, 12);
        String json = "{\"id\":\"" + eventId + "\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\""
                + order.getId() + "\",\"amount\":" + order.getTotalAmount().toPlainString() + "}}";
        byte[] raw = json.getBytes(StandardCharsets.UTF_8);
        long ts = clock.instant().getEpochSecond();
        String sigHex = signatureVerifier.computeSignatureHex(properties.payment().webhookSecret(), ts, raw);
        String header = "t=" + ts + ",v1=" + sigHex;

        return ResponseEntity.ok(paymentService.processWebhook(header, raw));
    }
}
