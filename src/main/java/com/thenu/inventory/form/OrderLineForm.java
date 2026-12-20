package com.thenu.inventory.form;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * One row of the order form: which product, and how many.
 *
 * The order screen shows several rows and the user fills in only some of them,
 * so a row with no product is "blank" and is ignored (see OrderForm.getFilledLines()).
 */
public class OrderLineForm {

    private Integer productId;

    // null passes @Min/@Max; isQuantityGivenForProduct() makes it required on filled rows
    @Min(value = 1, message = "{order.line.quantity.min}")
    @Max(value = 99999, message = "{order.line.quantity.max}")
    private Integer quantity;

    public OrderLineForm() {
    }

    public OrderLineForm(Integer productId, Integer quantity) {
        this.productId = productId;
        this.quantity = quantity;
    }

    public boolean isBlank() {
        return productId == null;
    }

    // A row with a product must have a quantity
    @AssertTrue(message = "{order.line.quantity.required}")
    public boolean isQuantityGivenForProduct() {
        return productId == null || quantity != null;
    }

    public Integer getProductId() {
        return productId;
    }

    public void setProductId(Integer productId) {
        this.productId = productId;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }
}
