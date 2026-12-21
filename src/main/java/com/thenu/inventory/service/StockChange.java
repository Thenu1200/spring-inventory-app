package com.thenu.inventory.service;

/**
 * The result of a stock change (入荷, and 棚卸調整 in the next step): which product,
 * and its stock before and after, for the message 「…を30個入荷しました（在庫 20 → 50）」.
 * A record, not the Product entity, so the controller gets plain values and never
 * touches a detached entity.
 */
public record StockChange(String sku, String productName, int before, int after) {

    public int change() {
        return after - before;
    }
}
