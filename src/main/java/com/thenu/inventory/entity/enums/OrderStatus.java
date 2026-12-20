package com.thenu.inventory.entity.enums;

/**
 * 受注ステータス (order status). Stored in orders.status as text ('RECEIVED', ...),
 * which matches the CHECK constraint chk_orders_status in V1.
 *
 * 状態遷移 (allowed transitions):
 *
 *              ship()
 *   RECEIVED ─────────▶ SHIPPED     (final)
 *       │
 *       └─────────────▶ CANCELLED   (final)
 *              cancel()
 */
public enum OrderStatus {
    RECEIVED,   // 受付: placed, stock already taken out
    SHIPPED,    // 出荷済: sent to the customer
    CANCELLED;  // キャンセル: stock returned

    // Key in messages.properties, so templates can show 受付 instead of RECEIVED:
    //   th:text="#{${order.status.messageKey}}"
    public String getMessageKey() {
        return "order.status." + name().toLowerCase();
    }

    // The whole transition table in one place.
    // A switch with no default: if someone adds a new status (e.g. PARTIALLY_SHIPPED),
    // this stops compiling until they decide its transitions.
    public boolean canMoveTo(OrderStatus next) {
        return switch (this) {
            case RECEIVED -> next == SHIPPED || next == CANCELLED;
            case SHIPPED, CANCELLED -> false;     // final states: no way back
        };
    }
}
