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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "rider_assignments")
public class RiderAssignment {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", columnDefinition = "CHAR(36)", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rider_id", columnDefinition = "CHAR(36)", nullable = false)
    private Rider rider;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "offer_id", columnDefinition = "CHAR(36)", nullable = false, unique = true)
    private RiderOffer offer;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 24, nullable = false)
    private AssignmentStatus status = AssignmentStatus.ASSIGNED;

    @Column(name = "assigned_at", columnDefinition = "DATETIME(3)", nullable = false)
    private Instant assignedAt;

    @Column(name = "completed_at", columnDefinition = "DATETIME(3)")
    private Instant completedAt;

    @Column(name = "released_at", columnDefinition = "DATETIME(3)")
    private Instant releasedAt;

    protected RiderAssignment() {}

    public RiderAssignment(String id, Order order, Rider rider, RiderOffer offer, Instant assignedAt) {
        this.id = id;
        this.order = order;
        this.rider = rider;
        this.offer = offer;
        this.status = AssignmentStatus.ASSIGNED;
        this.assignedAt = assignedAt;
    }

    public String getId() { return id; }
    public Order getOrder() { return order; }
    public Rider getRider() { return rider; }
    public RiderOffer getOffer() { return offer; }
    public AssignmentStatus getStatus() { return status; }
    public void setStatus(AssignmentStatus status) { this.status = status; }
    public Instant getAssignedAt() { return assignedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public Instant getReleasedAt() { return releasedAt; }
    public void setReleasedAt(Instant releasedAt) { this.releasedAt = releasedAt; }
}
