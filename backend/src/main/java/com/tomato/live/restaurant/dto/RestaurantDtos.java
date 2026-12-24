package com.tomato.live.restaurant.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public final class RestaurantDtos {

    private RestaurantDtos() {}

    public record RestaurantResponse(
            String id,
            String name,
            BigDecimal lat,
            BigDecimal lng,
            @JsonProperty("avg_prep_minutes") int avgPrepMinutes,
            @JsonProperty("is_open") boolean open,
            String address
    ) {}

    public record MenuItemResponse(
            String id,
            @JsonProperty("restaurant_id") String restaurantId,
            String name,
            String description,
            BigDecimal price,
            @JsonProperty("is_available") boolean available,
            String category,
            @JsonProperty("image_url") String imageUrl
    ) {}

    public record CreateMenuItemRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 1000) String description,
            @NotNull @DecimalMin("0.00") BigDecimal price,
            Boolean available,
            @Size(max = 64) String category,
            @Size(max = 512) String imageUrl
    ) {}

    public record UpdateMenuItemRequest(
            @Size(max = 160) String name,
            @Size(max = 1000) String description,
            @DecimalMin("0.00") BigDecimal price,
            Boolean available,
            @Size(max = 64) String category,
            @Size(max = 512) String imageUrl
    ) {}

    public record AvailabilityPatchRequest(
            boolean available
    ) {}
}
