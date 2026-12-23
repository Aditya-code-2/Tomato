package com.tomato.live.rider.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public final class RiderLocationDtos {

    private RiderLocationDtos() {}

    /**
     * Accepts lat/lng plus optional timestamp (ISO-8601 Instant).
     * Numeric validation is enforced in RiderLocationService to reject NaN/Infinity cleanly.
     */
    public record LocationUpdateRequest(
            @NotNull Double lat,
            @NotNull Double lng,
            @JsonProperty("timestamp")
            @JsonAlias({"ts", "recorded_at"})
            Instant timestamp,
            @JsonProperty("speed_kmh") Double speedKmh,
            Double heading
    ) {}

    public record LocationUpdateResponse(
            @JsonProperty("rider_id") String riderId,
            boolean accepted,
            boolean online,
            Double lat,
            Double lng,
            @JsonProperty("recorded_at") Instant recordedAt,
            String reason
    ) {}

    public record RiderPresenceResponse(
            @JsonProperty("rider_id") String riderId,
            boolean online,
            boolean fresh,
            Double lat,
            Double lng,
            Integer capacity,
            @JsonProperty("last_seen_at") Instant lastSeenAt,
            String source
    ) {}

    public record AvailabilityRequest(
            boolean online
    ) {}

    public record NearbyRiderResponse(
            @JsonProperty("rider_id") String riderId,
            @JsonProperty("distance_km") double distanceKm,
            double lat,
            double lng,
            int capacity,
            @JsonProperty("last_seen_at") Instant lastSeenAt
    ) {}
}
