package com.thenu.inventory.exception;

public class DuplicateCustomerCodeException extends RuntimeException {

    public DuplicateCustomerCodeException(String customerCode) {
        super("Customer with code already exists: " + customerCode);
    }
}
