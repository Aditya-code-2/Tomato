package com.tomato.live.tracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;

public final class TrackingDtos {

    private TrackingDtos() {}

    public record RiderLocationView(
            double lat,
            double lng,
            @JsonProperty("recorded_at") Instant recordedAt,
            boolean fresh
    ) {}

    public record RiderInfoView(
            String id,
            String name,
            @JsonProperty("active_deliveries") int activeDeliveries,
            int capacity
    ) {}

    public record EtaView(
            @JsonProperty("eta_seconds") Integer etaSeconds,
            @JsonProperty("eta_status") String etaStatus,
            @JsonProperty("distance_km") Double distanceKm,
            @JsonProperty("speed_kmh") Double speedKmh,
            @JsonProperty("computed_at") Instant computedAt
    ) {}

    public record TrackingSnapshot(
            @JsonProperty("order_id") String orderId,
            String status,
            @JsonProperty("payment_status") String paymentStatus,
            @JsonProperty("restaurant_id") String restaurantId,
            @JsonProperty("restaurant_name") String restaurantName,
            @JsonProperty("restaurant_lat") BigDecimal restaurantLat,
            @JsonProperty("restaurant_lng") BigDecimal restaurantLng,
            @JsonProperty("delivery_lat") BigDecimal deliveryLat,
            @JsonProperty("delivery_lng") BigDecimal deliveryLng,
            RiderInfoView rider,
            @JsonProperty("rider_location") RiderLocationView riderLocation,
            EtaView eta,
            @JsonProperty("progress_percent") int progressPercent,
            @JsonProperty("updated_at") Instant updatedAt
    ) {}

    public record TrackingEvent(
            String type, // snapshot, status, assigned, location
            @JsonProperty("order_id") String orderId,
            String status,
            @JsonProperty("rider_id") String riderId,
            @JsonProperty("rider_name") String riderName,
            @JsonProperty("rider_location") RiderLocationView riderLocation,
            EtaView eta,
            @JsonProperty("progress_percent") Integer progressPercent,
            Instant timestamp
    ) {}

    public record SseTicketResponse(
            String ticket,
            @JsonProperty("expires_in_seconds") long expiresInSeconds
    ) {}
}
