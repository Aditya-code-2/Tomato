package com.tomato.live.dispatch.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public final class DispatchDtos {

    private DispatchDtos() {}

    /**
     * Exact evaluation contract for GET /api/riders/:id/offers
     */
    public record RiderOffersResponse(
            List<OfferItem> offers
    ) {}

    public record OfferItem(
            @JsonProperty("offer_id") String offerId,
            @JsonProperty("order_id") String orderId
    ) {}

    public record AcceptOfferResponse(
            @JsonProperty("assignment_id") String assignmentId,
            @JsonProperty("offer_id") String offerId,
            @JsonProperty("order_id") String orderId,
            @JsonProperty("rider_id") String riderId,
            String status,
            @JsonProperty("assigned_at") Instant assignedAt
    ) {}

    public record RejectOfferResponse(
            @JsonProperty("offer_id") String offerId,
            @JsonProperty("order_id") String orderId,
            String status
    ) {}

    public record DispatchMessage(
            @JsonProperty("order_id") String orderId,
            @JsonProperty("event_key") String eventKey,
            int attempt
    ) {}

    public record OfferExpiryMessage(
            @JsonProperty("offer_id") String offerId,
            @JsonProperty("order_id") String orderId
    ) {}
}
