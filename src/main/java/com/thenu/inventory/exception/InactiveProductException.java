package com.thenu.inventory.exception;

// A deactivated product (e.g. 廃番, discontinued) can't be ordered or received (入荷)
public class InactiveProductException extends RuntimeException {

    private final String sku;
    private final String productName;

    public InactiveProductException(String sku, String productName) {
        super("Product is inactive: " + sku);
        this.sku = sku;
        this.productName = productName;
    }

    public String getSku() {
        return sku;
    }

    public String getProductName() {
        return productName;
    }
}
