package com.tomato.live.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "delivery_tracking_events")
public class DeliveryTrackingEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "BIGINT UNSIGNED")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", columnDefinition = "CHAR(36)", nullable = false)
    private Order order;

    @Column(name = "rider_id", length = 36, columnDefinition = "CHAR(36)")
    private String riderId;

    @Column(name = "event_type", length = 48, nullable = false)
    private String eventType;

    @Column(name = "from_status", length = 32)
    private String fromStatus;

    @Column(name = "to_status", length = 32)
    private String toStatus;

    @Column(name = "lat", precision = 9, scale = 6)
    private BigDecimal lat;

    @Column(name = "lng", precision = 9, scale = 6)
    private BigDecimal lng;

    @Column(name = "eta_seconds")
    private Integer etaSeconds;

    @Column(name = "metadata", columnDefinition = "JSON")
    private String metadata;

    @Column(name = "created_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant createdAt;

    protected DeliveryTrackingEvent() {}

    public DeliveryTrackingEvent(Order order,
                                 String riderId,
                                 String eventType,
                                 String fromStatus,
                                 String toStatus,
                                 String metadata,
                                 Instant createdAt) {
        this.order = order;
        this.riderId = riderId;
        this.eventType = eventType;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.metadata = metadata;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Order getOrder() { return order; }
    public String getRiderId() { return riderId; }
    public String getEventType() { return eventType; }
    public String getFromStatus() { return fromStatus; }
    public String getToStatus() { return toStatus; }
    public BigDecimal getLat() { return lat; }
    public BigDecimal getLng() { return lng; }
    public Integer getEtaSeconds() { return etaSeconds; }
    public String getMetadata() { return metadata; }
    public Instant getCreatedAt() { return createdAt; }
}
