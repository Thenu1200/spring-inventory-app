package com.thenu.inventory.entity.enums;

/**
 * 入出庫理由 (why stock changed). Stored in stock_movements.reason as text,
 * which matches the CHECK constraint chk_stock_movements_reason in V1.
 */
public enum MovementReason {
    PURCHASE,   // 入荷: stock received from a supplier (+)
    ORDER,      // 受注: stock taken out for an order (-)
    ADJUST,     // 棚卸調整: correction after a stock count (+ or -)
    CANCEL;     // キャンセル戻し: stock returned when an order is cancelled (+)

    public String getMessageKey() {
        return "stock.reason." + name().toLowerCase();
    }
}
