package com.thenu.inventory.form;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 受注登録フォーム (order entry form). Used by OrderService.placeOrder() now,
 * and by the order entry screen in step 5-5.
 */
public class OrderForm {

    // Number of product rows the order screen shows
    public static final int DEFAULT_LINE_COUNT = 5;

    @NotNull(message = "{order.customer.required}")
    private Integer customerId;

    // @Valid: also validate every OrderLineForm in the list
    @Valid
    private List<OrderLineForm> lines = new ArrayList<>();

    @Size(max = 50, message = "{order.customerPoNumber.size}")
    private String customerPoNumber;

    // <input type="date"> sends 2026-12-25 (ISO format); @DateTimeFormat tells Spring how to read it
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @FutureOrPresent(message = "{order.requestedDeliveryDate.past}")
    private LocalDate requestedDeliveryDate;

    // An empty form for the screen: DEFAULT_LINE_COUNT blank rows
    public static OrderForm withBlankLines() {
        OrderForm form = new OrderForm();
        for (int i = 0; i < DEFAULT_LINE_COUNT; i++) {
            form.lines.add(new OrderLineForm());
        }
        return form;
    }

    // The rows that actually have a product selected
    public List<OrderLineForm> getFilledLines() {
        return lines.stream().filter(line -> !line.isBlank()).toList();
    }

    @AssertTrue(message = "{order.lines.required}")
    public boolean isAnyLineFilled() {
        return !getFilledLines().isEmpty();
    }

    // order_items has UNIQUE (order_id, product_id), so one product may appear on only one row
    @AssertTrue(message = "{order.lines.duplicate}")
    public boolean isNoDuplicateProducts() {
        Set<Integer> seen = new HashSet<>();
        return getFilledLines().stream().allMatch(line -> seen.add(line.getProductId()));
    }

    // ---------- Getters and Setters ----------

    public Integer getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Integer customerId) {
        this.customerId = customerId;
    }

    public List<OrderLineForm> getLines() {
        return lines;
    }

    public void setLines(List<OrderLineForm> lines) {
        this.lines = lines;
    }

    public String getCustomerPoNumber() {
        return customerPoNumber;
    }

    // Empty → null, full-width → half-width (PO numbers are usually letters and digits)
    public void setCustomerPoNumber(String customerPoNumber) {
        String v = (customerPoNumber == null) ? null
                : Normalizer.normalize(customerPoNumber, Normalizer.Form.NFKC).trim();
        this.customerPoNumber = (v == null || v.isEmpty()) ? null : v;
    }

    public LocalDate getRequestedDeliveryDate() {
        return requestedDeliveryDate;
    }

    public void setRequestedDeliveryDate(LocalDate requestedDeliveryDate) {
        this.requestedDeliveryDate = requestedDeliveryDate;
    }
}
