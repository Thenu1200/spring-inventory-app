package com.thenu.inventory.exception;

// A deactivated customer (is_active = false) can't receive new orders
public class InactiveCustomerException extends RuntimeException {

    private final String customerCode;

    public InactiveCustomerException(String customerCode) {
        super("Customer is inactive: " + customerCode);
        this.customerCode = customerCode;
    }

    public String getCustomerCode() {
        return customerCode;
    }
}
