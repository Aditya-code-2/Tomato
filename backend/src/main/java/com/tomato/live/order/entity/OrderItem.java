package com.tomato.live.order.entity;

import com.tomato.live.restaurant.entity.RestaurantMenuItem;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "order_items")
public class OrderItem {

    @Id
    @Column(name = "id", length = 36, columnDefinition = "CHAR(36)", nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", columnDefinition = "CHAR(36)", nullable = false)
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "menu_item_id", columnDefinition = "CHAR(36)", nullable = false)
    private RestaurantMenuItem menuItem;

    @Column(name = "item_name_snapshot", length = 160, nullable = false)
    private String itemNameSnapshot;

    @Column(name = "unit_price_snapshot", precision = 10, scale = 2, nullable = false)
    private BigDecimal unitPriceSnapshot;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "line_total", precision = 10, scale = 2, nullable = false)
    private BigDecimal lineTotal;

    protected OrderItem() {}

    public OrderItem(String id,
                     RestaurantMenuItem menuItem,
                     String itemNameSnapshot,
                     BigDecimal unitPriceSnapshot,
                     int quantity,
                     BigDecimal lineTotal) {
        this.id = id;
        this.menuItem = menuItem;
        this.itemNameSnapshot = itemNameSnapshot;
        this.unitPriceSnapshot = unitPriceSnapshot;
        this.quantity = quantity;
        this.lineTotal = lineTotal;
    }

    void attachOrder(Order order) {
        this.order = order;
    }

    public String getId() { return id; }
    public Order getOrder() { return order; }
    public RestaurantMenuItem getMenuItem() { return menuItem; }
    public String getItemNameSnapshot() { return itemNameSnapshot; }
    public BigDecimal getUnitPriceSnapshot() { return unitPriceSnapshot; }
    public int getQuantity() { return quantity; }
    public BigDecimal getLineTotal() { return lineTotal; }
}
