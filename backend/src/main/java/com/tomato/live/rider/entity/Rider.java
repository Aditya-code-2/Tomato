package com.tomato.live.rider.entity;

import com.tomato.live.auth.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "riders")
@EntityListeners(AuditingEntityListener.class)
public class Rider {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", columnDefinition = "CHAR(36)", nullable = false, unique = true)
    private User user;

    @Column(name = "full_name", length = 120, nullable = false)
    private String fullName;

    @Column(name = "capacity", nullable = false)
    private int capacity = 2;

    @Column(name = "active_deliveries", nullable = false)
    private int activeDeliveries = 0;

    @Column(name = "reserved_offers", nullable = false)
    private int reservedOffers = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "availability", length = 24, nullable = false)
    private RiderAvailability availability = RiderAvailability.OFFLINE;

    @Column(name = "last_known_lat", precision = 9, scale = 6)
    private BigDecimal lastKnownLat;

    @Column(name = "last_known_lng", precision = 9, scale = 6)
    private BigDecimal lastKnownLng;

    @Column(name = "last_seen_at", columnDefinition = "DATETIME(3)")
    private Instant lastSeenAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @CreatedDate
    @Column(name = "created_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", columnDefinition = "DATETIME(3)", nullable = false)
    private Instant updatedAt;

    protected Rider() {}

    /**
     * Standard production rider factory: always starts OFFLINE with no coordinates
     * until the first valid GPS ping is received.
     */
    public static Rider createOffline(String id, User user, String fullName, int capacity) {
        Rider rider = new Rider();
        rider.id = id;
        rider.user = user;
        rider.fullName = fullName;
        rider.capacity = capacity;
        rider.activeDeliveries = 0;
        rider.reservedOffers = 0;
        rider.availability = RiderAvailability.OFFLINE;
        return rider;
    }

    /**
     * Isolated factory strictly for evaluation actors seeded via POST /api/eval/actors.
     * Starts ONLINE with initial coordinates and timestamp so automated dispatch tests
     * can discover the rider immediately while still honoring the 60s stale rule.
     */
    public static Rider createSeededForEval(String id,
                                            User user,
                                            String fullName,
                                            int capacity,
                                            BigDecimal lat,
                                            BigDecimal lng,
                                            Instant seenAt) {
        Rider rider = new Rider();
        rider.id = id;
        rider.user = user;
        rider.fullName = fullName;
        rider.capacity = capacity;
        rider.activeDeliveries = 0;
        rider.reservedOffers = 0;
        rider.availability = RiderAvailability.ONLINE;
        rider.lastKnownLat = lat;
        rider.lastKnownLng = lng;
        rider.lastSeenAt = seenAt;
        return rider;
    }

    public String getId() { return id; }
    public User getUser() { return user; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public int getCapacity() { return capacity; }
    public int getActiveDeliveries() { return activeDeliveries; }
    public int getReservedOffers() { return reservedOffers; }
    public RiderAvailability getAvailability() { return availability; }
    public void setAvailability(RiderAvailability availability) { this.availability = availability; }
    public BigDecimal getLastKnownLat() { return lastKnownLat; }
    public BigDecimal getLastKnownLng() { return lastKnownLng; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public int getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
