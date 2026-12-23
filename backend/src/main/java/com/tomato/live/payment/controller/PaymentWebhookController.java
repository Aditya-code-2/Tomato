package com.tomato.live.payment.controller;

import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.payment.dto.PaymentDtos;
import com.tomato.live.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
@Tag(name = "Payments", description = "Secure HMAC-SHA256 payment webhook processing and payment lookup")
public class PaymentWebhookController {

    private final PaymentService paymentService;

    public PaymentWebhookController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /**
     * Reads raw byte[] body verbatim so HMAC-SHA256 signature verification
     * operates on the exact bytes sent by the payment provider.
     */
    @PostMapping(value = "/webhook", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Receive signed payment webhook events (HMAC-SHA256 over raw body)")
    public ResponseEntity<PaymentDtos.WebhookAckResponse> handleWebhook(
            @RequestHeader(value = "X-Signature", required = false) String signatureHeader,
            @RequestBody byte[] rawBody) {
        return ResponseEntity.ok(paymentService.processWebhook(signatureHeader, rawBody));
    }

    @GetMapping("/orders/{orderId}")
    @Operation(summary = "Get the latest payment record for an order (ownership verified)")
    public ResponseEntity<PaymentDtos.PaymentSummaryResponse> getPaymentForOrder(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String orderId) {
        return ResponseEntity.ok(paymentService.getLatestPaymentForOrder(principal, orderId));
    }
}
