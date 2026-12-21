package com.thenu.inventory.entity.enums;

/**
 * 在庫状態 (stock level) of a product, worked out from its stock and its 発注点 (reorder_level).
 * Not stored anywhere: Product.getStockLevel() calculates it every time, so it can never be out of date.
 *
 * The enum order is also the order of urgency (OUT first), used for sorting.
 */
public enum StockLevel {
    OUT,    // 在庫切れ: stock = 0
    LOW,    // 要発注: stock <= reorder_level (time to order more from the supplier)
    OK;     // 適正

    public String getMessageKey() {
        return "stock.level." + name().toLowerCase();
    }

    // 在庫切れ also needs ordering: both show up under 「要発注のみ」
    public boolean needsReorder() {
        return this != OK;
    }
}
