package com.thenu.inventory.exception;

public class CategoryInUseException extends RuntimeException {
    
    public CategoryInUseException(Integer id) {
        super("Category is in use and cannot be deleted: id=" + id);
    }
    
}
