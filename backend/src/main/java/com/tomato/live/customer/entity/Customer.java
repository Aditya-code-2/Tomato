package com.tomato.live.customer.entity;

import com.tomato.live.auth.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "customers")
@EntityListeners(AuditingEntityListener.class)
public class Customer {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", columnDefinition = "CHAR(36)", nullable = false, unique = true)
    private User user;

    @Column(name = "full_name", length = 120, nullable = false)
    private String fullName;

    @Column(name = "default_address", length = 255)
    private String defaultAddress;

    @Column(name = "default_lat", precision = 9, scale = 6)
    private BigDecimal defaultLat;

    @Column(name = "default_lng", precision = 9, scale = 6)
    private BigDecimal defaultLng;

    @CreatedDate
    @Column(name = "created_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", columnDefinition = "DATETIME(3)", nullable = false)
    private Instant updatedAt;

    protected Customer() {}

    public Customer(String id, User user, String fullName, String defaultAddress, BigDecimal defaultLat, BigDecimal defaultLng) {
        this.id = id;
        this.user = user;
        this.fullName = fullName;
        this.defaultAddress = defaultAddress;
        this.defaultLat = defaultLat;
        this.defaultLng = defaultLng;
    }

    public String getId() { return id; }
    public User getUser() { return user; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getDefaultAddress() { return defaultAddress; }
    public void setDefaultAddress(String defaultAddress) { this.defaultAddress = defaultAddress; }
    public BigDecimal getDefaultLat() { return defaultLat; }
    public void setDefaultLat(BigDecimal defaultLat) { this.defaultLat = defaultLat; }
    public BigDecimal getDefaultLng() { return defaultLng; }
    public void setDefaultLng(BigDecimal defaultLng) { this.defaultLng = defaultLng; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
