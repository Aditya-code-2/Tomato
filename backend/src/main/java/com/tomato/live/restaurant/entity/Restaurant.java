package com.tomato.live.restaurant.entity;

import com.tomato.live.auth.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "restaurants")
@EntityListeners(AuditingEntityListener.class)
public class Restaurant {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", columnDefinition = "CHAR(36)", nullable = false)
    private User user;

    @Column(name = "name", length = 160, nullable = false)
    private String name;

    @Column(name = "lat", precision = 9, scale = 6, nullable = false)
    private BigDecimal lat;

    @Column(name = "lng", precision = 9, scale = 6, nullable = false)
    private BigDecimal lng;

    @Column(name = "avg_prep_minutes", nullable = false)
    private int avgPrepMinutes = 15;

    @Column(name = "is_open", nullable = false)
    private boolean open = true;

    @Column(name = "address", length = 255)
    private String address;

    @CreatedDate
    @Column(name = "created_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", columnDefinition = "DATETIME(3)", nullable = false)
    private Instant updatedAt;

    protected Restaurant() {}

    public Restaurant(String id, User user, String name, BigDecimal lat, BigDecimal lng, int avgPrepMinutes, String address) {
        this.id = id;
        this.user = user;
        this.name = name;
        this.lat = lat;
        this.lng = lng;
        this.avgPrepMinutes = avgPrepMinutes;
        this.address = address;
        this.open = true;
    }

    public String getId() { return id; }
    public User getUser() { return user; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public BigDecimal getLat() { return lat; }
    public BigDecimal getLng() { return lng; }
    public int getAvgPrepMinutes() { return avgPrepMinutes; }
    public void setAvgPrepMinutes(int avgPrepMinutes) { this.avgPrepMinutes = avgPrepMinutes; }
    public boolean isOpen() { return open; }
    public void setOpen(boolean open) { this.open = open; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
