package com.tomato.live.order.entity;

import com.tomato.live.customer.entity.Customer;
import com.tomato.live.restaurant.entity.Restaurant;
import com.tomato.live.rider.entity.Rider;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
@EntityListeners(AuditingEntityListener.class)
public class Order {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", columnDefinition = "CHAR(36)", nullable = false)
    private Customer customer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "restaurant_id", columnDefinition = "CHAR(36)", nullable = false)
    private Restaurant restaurant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_rider_id", columnDefinition = "CHAR(36)")
    private Rider assignedRider;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 24, nullable = false)
    private OrderStatus status = OrderStatus.PLACED;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", length = 24, nullable = false)
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;

    @Column(name = "total_amount", precision = 10, scale = 2, nullable = false)
    private BigDecimal totalAmount;

    @Column(name = "currency", length = 3, columnDefinition = "CHAR(3)", nullable = false)
    private String currency = "INR";

    @Column(name = "delivery_lat", precision = 9, scale = 6, nullable = false)
    private BigDecimal deliveryLat;

    @Column(name = "delivery_lng", precision = 9, scale = 6, nullable = false)
    private BigDecimal deliveryLng;

    @Column(name = "delivery_address", length = 255)
    private String deliveryAddress;

    @Column(name = "idempotency_key", length = 64)
    private String idempotencyKey;

    @Column(name = "dispatch_attempts", nullable = false)
    private int dispatchAttempts = 0;

    @Column(name = "current_radius_m", nullable = false)
    private int currentRadiusM = 2000;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @Column(name = "accepted_at", columnDefinition = "DATETIME(3)")
    private Instant acceptedAt;

    @Column(name = "ready_at", columnDefinition = "DATETIME(3)")
    private Instant readyAt;

    @Column(name = "picked_up_at", columnDefinition = "DATETIME(3)")
    private Instant pickedUpAt;

    @Column(name = "delivered_at", columnDefinition = "DATETIME(3)")
    private Instant deliveredAt;

    @Column(name = "cancelled_at", columnDefinition = "DATETIME(3)")
    private Instant cancelledAt;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @CreatedDate
    @Column(name = "created_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", columnDefinition = "DATETIME(3)", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    protected Order() {}

    public Order(String id,
                 Customer customer,
                 Restaurant restaurant,
                 BigDecimal totalAmount,
                 String currency,
                 BigDecimal deliveryLat,
                 BigDecimal deliveryLng,
                 String deliveryAddress,
                 String idempotencyKey) {
        this.id = id;
        this.customer = customer;
        this.restaurant = restaurant;
        this.status = OrderStatus.PLACED;
        this.paymentStatus = PaymentStatus.PENDING;
        this.totalAmount = totalAmount;
        this.currency = currency;
        this.deliveryLat = deliveryLat;
        this.deliveryLng = deliveryLng;
        this.deliveryAddress = deliveryAddress;
        this.idempotencyKey = idempotencyKey;
    }

    public void addItem(OrderItem item) {
        items.add(item);
        item.attachOrder(this);
    }

    public String getId() { return id; }
    public Customer getCustomer() { return customer; }
    public Restaurant getRestaurant() { return restaurant; }
    public Rider getAssignedRider() { return assignedRider; }
    public void setAssignedRider(Rider assignedRider) { this.assignedRider = assignedRider; }
    public OrderStatus getStatus() { return status; }
    public void setStatus(OrderStatus status) { this.status = status; }
    public PaymentStatus getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(PaymentStatus paymentStatus) { this.paymentStatus = paymentStatus; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public String getCurrency() { return currency; }
    public BigDecimal getDeliveryLat() { return deliveryLat; }
    public BigDecimal getDeliveryLng() { return deliveryLng; }
    public String getDeliveryAddress() { return deliveryAddress; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public int getDispatchAttempts() { return dispatchAttempts; }
    public void setDispatchAttempts(int dispatchAttempts) { this.dispatchAttempts = dispatchAttempts; }
    public int getCurrentRadiusM() { return currentRadiusM; }
    public void setCurrentRadiusM(int currentRadiusM) { this.currentRadiusM = currentRadiusM; }
    public int getVersion() { return version; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public void setAcceptedAt(Instant acceptedAt) { this.acceptedAt = acceptedAt; }
    public Instant getReadyAt() { return readyAt; }
    public void setReadyAt(Instant readyAt) { this.readyAt = readyAt; }
    public Instant getPickedUpAt() { return pickedUpAt; }
    public void setPickedUpAt(Instant pickedUpAt) { this.pickedUpAt = pickedUpAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(Instant deliveredAt) { this.deliveredAt = deliveredAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }
    public String getCancelReason() { return cancelReason; }
    public void setCancelReason(String cancelReason) { this.cancelReason = cancelReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<OrderItem> getItems() { return items; }
}
