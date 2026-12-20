package com.thenu.inventory.entity;

import java.time.LocalDateTime;

import com.thenu.inventory.entity.enums.MovementReason;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * 入出庫履歴: one change to a product's stock. This is an audit trail,
 * so a movement is never edited after it is created: there are no setters.
 */
@Entity
@Table(name = "stock_movements")
public class StockMovement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id")
    private Product product;

    // + for stock coming in, - for stock going out. Never 0 (CHECK chk_stock_movements_qty)
    @Column(nullable = false)
    private Integer changeQty;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MovementReason reason;

    // Only ORDER and CANCEL movements belong to an order, so this can be null
    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "order_id")
    private Order order;

    // Set by MySQL (DEFAULT CURRENT_TIMESTAMP)
    @Column(insertable = false, updatable = false)
    private LocalDateTime createdAt;

    protected StockMovement() {
    }

    public StockMovement(Product product, int changeQty, MovementReason reason, Order order) {
        this.product = product;
        this.changeQty = changeQty;
        this.reason = reason;
        this.order = order;
    }

    // ---------- Getters (no setters: history is never changed) ----------

    public Integer getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public Integer getChangeQty() {
        return changeQty;
    }

    public MovementReason getReason() {
        return reason;
    }

    public Order getOrder() {
        return order;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
