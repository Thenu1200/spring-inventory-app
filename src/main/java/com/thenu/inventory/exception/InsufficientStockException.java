package com.thenu.inventory.exception;

// 在庫不足: an order line asks for more than is in stock.
// It carries the details so the order screen can show which product is short and by how much.
public class InsufficientStockException extends RuntimeException {

    private final String sku;
    private final String productName;
    private final int available;
    private final int requested;

    public InsufficientStockException(String sku, String productName, int available, int requested) {
        super("Insufficient stock for " + sku + ": available " + available + ", requested " + requested);
        this.sku = sku;
        this.productName = productName;
        this.available = available;
        this.requested = requested;
    }

    public String getSku() {
        return sku;
    }

    public String getProductName() {
        return productName;
    }

    public int getAvailable() {
        return available;
    }

    public int getRequested() {
        return requested;
    }
}
