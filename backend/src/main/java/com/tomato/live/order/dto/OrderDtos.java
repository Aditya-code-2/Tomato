package com.tomato.live.order.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.tomato.live.order.entity.OrderStatus;
import com.tomato.live.order.entity.PaymentStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class OrderDtos {

    private OrderDtos() {}

    public record CreateOrderRequest(
            @JsonProperty("restaurant_id")
            @JsonAlias("restaurantId")
            @NotBlank
            String restaurantId,

            @NotEmpty
            @Valid
            List<OrderItemRequest> items,

            @JsonProperty("delivery_lat")
            @JsonAlias("deliveryLat")
            @DecimalMin("-90.0") @DecimalMax("90.0")
            BigDecimal deliveryLat,

            @JsonProperty("delivery_lng")
            @JsonAlias("deliveryLng")
            @DecimalMin("-180.0") @DecimalMax("180.0")
            BigDecimal deliveryLng,

            @JsonProperty("delivery_address")
            @JsonAlias("deliveryAddress")
            @Size(max = 255)
            String deliveryAddress
    ) {}

    public record OrderItemRequest(
            @JsonProperty("menu_item_id")
            @JsonAlias("menuItemId")
            @NotBlank
            String menuItemId,

            @Min(1) @Max(50)
            int quantity
    ) {}

    public record UpdateOrderStatusRequest(
            @NotNull
            OrderStatus status,

            @Size(max = 255)
            String reason
    ) {}

    public record OrderResponse(
            String id,
            @JsonProperty("order_id") String orderId,
            @JsonProperty("customer_id") String customerId,
            @JsonProperty("restaurant_id") String restaurantId,
            @JsonProperty("restaurant_name") String restaurantName,
            @JsonProperty("assigned_rider_id") String assignedRiderId,
            OrderStatus status,
            @JsonProperty("payment_status") PaymentStatus paymentStatus,
            @JsonProperty("total_amount") BigDecimal totalAmount,
            String currency,
            @JsonProperty("delivery_lat") BigDecimal deliveryLat,
            @JsonProperty("delivery_lng") BigDecimal deliveryLng,
            @JsonProperty("delivery_address") String deliveryAddress,
            List<OrderItemResponse> items,
            @JsonProperty("accepted_at") Instant acceptedAt,
            @JsonProperty("ready_at") Instant readyAt,
            @JsonProperty("picked_up_at") Instant pickedUpAt,
            @JsonProperty("delivered_at") Instant deliveredAt,
            @JsonProperty("cancelled_at") Instant cancelledAt,
            @JsonProperty("cancel_reason") String cancelReason,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt
    ) {}

    public record OrderItemResponse(
            String id,
            @JsonProperty("menu_item_id") String menuItemId,
            String name,
            @JsonProperty("unit_price") BigDecimal unitPrice,
            int quantity,
            @JsonProperty("line_total") BigDecimal lineTotal
    ) {}

    public record StatusEventResponse(
            Long id,
            @JsonProperty("event_type") String eventType,
            @JsonProperty("from_status") String fromStatus,
            @JsonProperty("to_status") String toStatus,
            @JsonProperty("rider_id") String riderId,
            @JsonProperty("created_at") Instant createdAt
    ) {}

    public record OrderDetailResponse(
            OrderResponse order,
            List<StatusEventResponse> history
    ) {}
}
