package com.tomato.live.dispatch.entity;

import com.tomato.live.order.entity.Order;
import com.tomato.live.rider.entity.Rider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "rider_offers")
public class RiderOffer {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", columnDefinition = "CHAR(36)", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rider_id", columnDefinition = "CHAR(36)", nullable = false)
    private Rider rider;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 24, nullable = false)
    private OfferStatus status = OfferStatus.PENDING;

    @Column(name = "distance_km", precision = 8, scale = 2)
    private BigDecimal distanceKm;

    @Column(name = "rank_score", precision = 8, scale = 3)
    private BigDecimal rankScore;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber = 1;

    @Column(name = "expires_at", columnDefinition = "DATETIME(3)", nullable = false)
    private Instant expiresAt;

    @Column(name = "responded_at", columnDefinition = "DATETIME(3)")
    private Instant respondedAt;

    @Column(name = "created_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant createdAt;

    protected RiderOffer() {}

    public RiderOffer(String id,
                      Order order,
                      Rider rider,
                      BigDecimal distanceKm,
                      BigDecimal rankScore,
                      int attemptNumber,
                      Instant expiresAt,
                      Instant createdAt) {
        this.id = id;
        this.order = order;
        this.rider = rider;
        this.status = OfferStatus.PENDING;
        this.distanceKm = distanceKm;
        this.rankScore = rankScore;
        this.attemptNumber = attemptNumber;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public String getId() { return id; }
    public Order getOrder() { return order; }
    public Rider getRider() { return rider; }
    public OfferStatus getStatus() { return status; }
    public void setStatus(OfferStatus status) { this.status = status; }
    public BigDecimal getDistanceKm() { return distanceKm; }
    public BigDecimal getRankScore() { return rankScore; }
    public int getAttemptNumber() { return attemptNumber; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getRespondedAt() { return respondedAt; }
    public void setRespondedAt(Instant respondedAt) { this.respondedAt = respondedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
