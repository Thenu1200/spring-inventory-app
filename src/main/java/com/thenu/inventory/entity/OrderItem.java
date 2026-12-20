package com.thenu.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

// 受注明細 (one line of an order)
@Entity
@Table(name = "order_items")
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id")
    private Product product;

    @Column(nullable = false)
    private Integer quantity;

    // Copies of the product's price and tax rate AT THE TIME OF THE ORDER.
    // If the product's price changes later, this order must not change.
    @Column(nullable = false)
    private Integer unitPrice;

    @Column(nullable = false, columnDefinition = "TINYINT")
    private Integer taxRate;

    // JPA needs a no-argument constructor. protected: application code uses the one below.
    protected OrderItem() {
    }

    // The only way to create a line item: price and tax rate are always copied from the product
    public OrderItem(Product product, int quantity) {
        this.product = product;
        this.quantity = quantity;
        this.unitPrice = product.getUnitPrice();
        this.taxRate = product.getTaxRate();
    }

    // 小計 (line total before tax). Not a column, because it has no field.
    // multiplyExact throws ArithmeticException instead of silently returning a wrong
    // (wrapped-around) number if price × quantity is too big for an int
    public int getLineTotal() {
        return Math.multiplyExact(unitPrice, quantity);
    }

    // Package-private: only Order.addItem() should set this
    void setOrder(Order order) {
        this.order = order;
    }

    // ---------- Getters ----------

    public Integer getId() {
        return id;
    }

    public Order getOrder() {
        return order;
    }

    public Product getProduct() {
        return product;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public Integer getUnitPrice() {
        return unitPrice;
    }

    public Integer getTaxRate() {
        return taxRate;
    }
}
