package com.thenu.inventory.service;

/**
 * 在庫状況の件数 (counts for the summary at the top of 在庫一覧, and later the dashboard).
 * Built directly by the JPQL query ProductRepository.stockSummary() ("SELECT new ...").
 *
 * outOfStock : active products with stock = 0                      (在庫切れ)
 * low        : active products with 0 < stock <= reorder_level     (要発注, not counting 在庫切れ)
 */
public record StockSummary(long outOfStock, long low) {

    // Everything that needs ordering: the number 「要発注のみ」 shows
    public long needsReorder() {
        return outOfStock + low;
    }
}
