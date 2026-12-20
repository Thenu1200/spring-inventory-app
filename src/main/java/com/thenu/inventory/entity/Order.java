package com.thenu.inventory.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.thenu.inventory.entity.enums.OrderStatus;
import com.thenu.inventory.exception.IllegalOrderStatusException;

import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

// The class can be called Order, but ORDER is a reserved word in SQL,
// which is why the table is "orders"
@Entity
@Table(name = "orders")
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    // 受注番号, e.g. ORD-20261201-0001
    @Column(nullable = false, length = 20)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    @Column(nullable = false)
    private LocalDateTime orderDate;

    // STRING stores 'RECEIVED'. Never use the default ORDINAL (0, 1, 2):
    // reordering the enum would silently change the meaning of existing rows
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status = OrderStatus.RECEIVED;

    // Amounts in yen. No setters: use applyAmounts(), which keeps total = subtotal + tax
    // (the same rule as the CHECK constraint chk_orders_total)
    @Column(nullable = false)
    private Integer subtotal = 0;

    @Column(nullable = false)
    private Integer taxAmount = 0;

    @Column(nullable = false)
    private Integer total = 0;

    // 配送先: a copy of the address at the time of the order (see copyShippingAddressFrom)
    @Column(nullable = false, columnDefinition = "CHAR(8)")
    private String shipPostalCode;

    @Column(nullable = false, length = 10)
    private String shipPrefecture;

    @Column(nullable = false, length = 100)
    private String shipCity;

    @Column(nullable = false, length = 200)
    private String shipAddressLine;

    @Column(length = 100)
    private String shipBuilding;

    @Column(length = 100)
    private String shipContactName;

    // 客先注文番号: the customer's own purchase order number (optional)
    @Column(length = 50)
    private String customerPoNumber;

    // 希望納期: a DATE column, so LocalDate (no time of day)
    private LocalDate requestedDeliveryDate;

    @Column(insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    // 受注明細. mappedBy = "order": the foreign key is OrderItem.order (order_items.order_id).
    // cascade ALL: saving the order saves its items too.
    // orphanRemoval: an item removed from this list is deleted from the table.
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();

    // ---------- business methods ----------

    // Always add items through this method: it sets BOTH sides of the relationship.
    // Forgetting item.setOrder(this) would save order_id = NULL.
    public void addItem(OrderItem item) {
        items.add(item);
        item.setOrder(this);
    }

    public void applyAmounts(int subtotal, int taxAmount) {
        this.subtotal = subtotal;
        this.taxAmount = taxAmount;
        this.total = subtotal + taxAmount;
    }

    // Default delivery address = the customer's registered address and contact person
    public void copyShippingAddressFrom(Customer customer) {
        this.shipPostalCode = customer.getPostalCode();
        this.shipPrefecture = customer.getPrefecture();
        this.shipCity = customer.getCity();
        this.shipAddressLine = customer.getAddressLine();
        this.shipBuilding = customer.getBuilding();
        this.shipContactName = customer.getContactFullName();
    }

    // Full delivery address on one line, for screens: 東京都千代田区丸の内1-1-1 サンプルビル 5F
    public String getShipFullAddress() {
        String address = shipPrefecture + shipCity + shipAddressLine;
        return (shipBuilding == null) ? address : address + " " + shipBuilding;
    }

    // ---------- status changes (状態遷移, the rules are in OrderStatus.canMoveTo) ----------

    // 出荷: status only. The stock was already taken out when the order was placed.
    public void ship() {
        moveTo(OrderStatus.SHIPPED);
    }

    // キャンセル: status only. Returning the stock needs locked products and stock movements,
    // so OrderService.cancel() does that, after this check has passed.
    public void cancel() {
        moveTo(OrderStatus.CANCELLED);
    }

    // For the detail screen: show the 出荷 / キャンセル buttons only when they can work
    public boolean isShippable() {
        return status.canMoveTo(OrderStatus.SHIPPED);
    }

    public boolean isCancellable() {
        return status.canMoveTo(OrderStatus.CANCELLED);
    }

    // The ONLY way the status changes: there is no setStatus()
    private void moveTo(OrderStatus next) {
        if (!status.canMoveTo(next)) {
            throw new IllegalOrderStatusException(orderNumber, status, next);
        }
        this.status = next;
    }

    // ---------- Getters and Setters ----------

    public Integer getId() {
        return id;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public void setOrderNumber(String orderNumber) {
        this.orderNumber = orderNumber;
    }

    public Customer getCustomer() {
        return customer;
    }

    public void setCustomer(Customer customer) {
        this.customer = customer;
    }

    public LocalDateTime getOrderDate() {
        return orderDate;
    }

    public void setOrderDate(LocalDateTime orderDate) {
        this.orderDate = orderDate;
    }

    // No setter: the status changes only through ship() / cancel()
    public OrderStatus getStatus() {
        return status;
    }

    public Integer getSubtotal() {
        return subtotal;
    }

    public Integer getTaxAmount() {
        return taxAmount;
    }

    public Integer getTotal() {
        return total;
    }

    public String getShipPostalCode() {
        return shipPostalCode;
    }

    public void setShipPostalCode(String shipPostalCode) {
        this.shipPostalCode = shipPostalCode;
    }

    public String getShipPrefecture() {
        return shipPrefecture;
    }

    public void setShipPrefecture(String shipPrefecture) {
        this.shipPrefecture = shipPrefecture;
    }

    public String getShipCity() {
        return shipCity;
    }

    public void setShipCity(String shipCity) {
        this.shipCity = shipCity;
    }

    public String getShipAddressLine() {
        return shipAddressLine;
    }

    public void setShipAddressLine(String shipAddressLine) {
        this.shipAddressLine = shipAddressLine;
    }

    public String getShipBuilding() {
        return shipBuilding;
    }

    public void setShipBuilding(String shipBuilding) {
        this.shipBuilding = shipBuilding;
    }

    public String getShipContactName() {
        return shipContactName;
    }

    public void setShipContactName(String shipContactName) {
        this.shipContactName = shipContactName;
    }

    public String getCustomerPoNumber() {
        return customerPoNumber;
    }

    public void setCustomerPoNumber(String customerPoNumber) {
        this.customerPoNumber = customerPoNumber;
    }

    public LocalDate getRequestedDeliveryDate() {
        return requestedDeliveryDate;
    }

    public void setRequestedDeliveryDate(LocalDate requestedDeliveryDate) {
        this.requestedDeliveryDate = requestedDeliveryDate;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    // Read-only view: callers must use addItem(), not getItems().add()
    public List<OrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }
}
