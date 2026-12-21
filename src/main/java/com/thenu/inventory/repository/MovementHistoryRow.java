package com.thenu.inventory.repository;

import java.time.LocalDateTime;

import com.thenu.inventory.entity.enums.MovementReason;

/**
 * One row of 入出庫履歴, read by StockMovementRepository.findHistory (a native query).
 *
 * A projection, not the StockMovement entity: two columns aren't fields of the entity
 * (balance, calculated by a window function, and the order number from a JOIN).
 * Spring Data matches each getter to a column alias of the query (getChangeQty ↔ changeQty).
 */
public interface MovementHistoryRow {

    Integer getId();

    LocalDateTime getCreatedAt();

    String getReason();            // the text stored in the column: 'PURCHASE', 'ORDER', ...

    Integer getChangeQty();        // + in, - out

    Long getBalance();             // 残高: stock right after this movement

    Integer getOrderId();          // ORDER / CANCEL rows only

    String getOrderNumber();       // ORDER / CANCEL rows only

    String getNote();

    // For the template: the enum, so the badge can use its message key (入荷, 受注, ...)
    default MovementReason getReasonType() {
        return MovementReason.valueOf(getReason());
    }
}
