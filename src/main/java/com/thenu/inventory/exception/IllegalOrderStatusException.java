package com.thenu.inventory.exception;

import com.thenu.inventory.entity.enums.OrderStatus;

/**
 * An order can't move from its current status to the requested one,
 * e.g. cancelling an order that is already 出荷済 or already キャンセル.
 *
 * Unchecked (RuntimeException) on purpose: @Transactional only rolls back
 * for unchecked exceptions, so nothing done before the throw is saved.
 */
public class IllegalOrderStatusException extends RuntimeException {

    private final String orderNumber;
    private final OrderStatus currentStatus;
    private final OrderStatus requestedStatus;

    public IllegalOrderStatusException(String orderNumber, OrderStatus currentStatus, OrderStatus requestedStatus) {
        super("Order " + orderNumber + " can't move from " + currentStatus + " to " + requestedStatus);
        this.orderNumber = orderNumber;
        this.currentStatus = currentStatus;
        this.requestedStatus = requestedStatus;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public OrderStatus getCurrentStatus() {
        return currentStatus;
    }

    public OrderStatus getRequestedStatus() {
        return requestedStatus;
    }
}
