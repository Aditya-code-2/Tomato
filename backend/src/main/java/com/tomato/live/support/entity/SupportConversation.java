package com.tomato.live.support.entity;

import com.tomato.live.customer.entity.Customer;
import com.tomato.live.order.entity.Order;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

@Entity
@Table(name = "support_conversations")
@EntityListeners(AuditingEntityListener.class)
public class SupportConversation {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", columnDefinition = "CHAR(36)", nullable = false)
    private Customer customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", columnDefinition = "CHAR(36)")
    private Order order;

    @Enumerated(EnumType.STRING)
    @Column(name = "delay_category", length = 32, nullable = false)
    private DelayCategory delayCategory = DelayCategory.NONE;

    @Column(name = "status", length = 24, nullable = false)
    private String status = "OPEN";

    @CreatedDate
    @Column(name = "created_at", columnDefinition = "DATETIME(3)", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", columnDefinition = "DATETIME(3)", nullable = false)
    private Instant updatedAt;

    protected SupportConversation() {}

    public SupportConversation(String id, Customer customer, Order order, DelayCategory delayCategory) {
        this.id = id;
        this.customer = customer;
        this.order = order;
        this.delayCategory = delayCategory;
        this.status = "OPEN";
    }

    public String getId() { return id; }
    public Customer getCustomer() { return customer; }
    public Order getOrder() { return order; }
    public DelayCategory getDelayCategory() { return delayCategory; }
    public void setDelayCategory(DelayCategory delayCategory) { this.delayCategory = delayCategory; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
