package com.thenu.inventory.form;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.format.annotation.DateTimeFormat;

import com.thenu.inventory.entity.enums.OrderStatus;

/**
 * 受注一覧の検索条件 (order list filters). Bound from the URL of a GET form:
 *   /orders?status=RECEIVED&keyword=サンプル&dateFrom=2026-12-01&dateTo=2026-12-20
 * Every field is optional; an empty field means "don't filter on this".
 */
public class OrderSearchForm {

    private OrderStatus status;        // "" in the URL → null (all statuses)

    private String keyword;            // order number, company name or its kana

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateFrom;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateTo;

    public boolean isEmpty() {
        return status == null && keyword == null && dateFrom == null && dateTo == null;
    }

    // 受注日 is a date AND time. "From 12/01" = from 12/01 00:00 (inclusive).
    public LocalDateTime getOrderedFrom() {
        return (dateFrom == null) ? null : dateFrom.atStartOfDay();
    }

    // "Up to 12/20" must include orders placed during the 20th, so the limit is
    // 12/21 00:00 EXCLUSIVE. Using "<= 12/20 00:00" would miss the whole last day.
    public LocalDateTime getOrderedBefore() {
        return (dateTo == null) ? null : dateTo.plusDays(1).atStartOfDay();
    }

    // ---------- Getters and Setters ----------

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public String getKeyword() {
        return keyword;
    }

    // NFKC (ｻﾝﾌﾟﾙ → サンプル, ＯＲＤ → ORD), trimmed; empty → null.
    // The collation (utf8mb4_ja_0900_as_cs) is case-sensitive, so an order number typed
    // in lower case ("ord-2026...") is upper-cased; company names are left as typed.
    public void setKeyword(String keyword) {
        String v = (keyword == null) ? "" : Normalizer.normalize(keyword, Normalizer.Form.NFKC).trim();
        if (v.isEmpty()) {
            this.keyword = null;
        } else if (v.toUpperCase().startsWith("ORD-")) {
            this.keyword = v.toUpperCase();
        } else {
            this.keyword = v;
        }
    }

    public LocalDate getDateFrom() {
        return dateFrom;
    }

    public void setDateFrom(LocalDate dateFrom) {
        this.dateFrom = dateFrom;
    }

    public LocalDate getDateTo() {
        return dateTo;
    }

    public void setDateTo(LocalDate dateTo) {
        this.dateTo = dateTo;
    }
}
