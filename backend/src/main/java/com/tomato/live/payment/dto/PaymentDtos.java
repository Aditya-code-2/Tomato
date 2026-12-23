package com.tomato.live.payment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public final class PaymentDtos {

    private PaymentDtos() {}

    public record PaymentWebhookPayload(
            @NotBlank String id,
            @NotBlank String type,
            @NotNull @Valid WebhookData data
    ) {}

    public record WebhookData(
            @JsonProperty("order_id") @NotBlank String orderId,
            @NotNull @DecimalMin("0.00") BigDecimal amount
    ) {}

    public record WebhookAckResponse(
            String status,
            @JsonProperty("event_id") String eventId,
            @JsonProperty("order_id") String orderId,
            @JsonProperty("payment_status") String paymentStatus,
            @JsonProperty("order_status") String orderStatus
    ) {}

    public record PaymentSummaryResponse(
            String id,
            @JsonProperty("order_id") String orderId,
            @JsonProperty("provider_payment_id") String providerPaymentId,
            BigDecimal amount,
            String currency,
            String status
    ) {}

    public record MockPayRequest(
            @JsonProperty("order_id") @NotBlank String orderId
    ) {}
}
