package com.thenu.inventory.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.thenu.inventory.entity.StockMovement;

public interface StockMovementRepository extends JpaRepository<StockMovement, Integer> {

    /**
     * 入出庫履歴: one page of a product's movements, newest first, each with its 残高 (running balance).
     *
     * 残高 = the sum of every movement up to and including this one, calculated by a window function:
     *   SUM(change_qty) OVER (ORDER BY created_at, id)
     * A window function is SQL, not JPQL, hence nativeQuery = true.
     *
     * Why the subquery: the 区分 filter must be applied AFTER the balance is calculated.
     * Filtering inside would make the window add up only the filtered rows (e.g. only
     * adjustments), and every 残高 would be wrong.
     *
     * Why "created_at, id": created_at is stored to the second, so two movements can share it.
     * With ORDER BY created_at alone, rows with the same time are "peers", and the default
     * window frame (RANGE ... CURRENT ROW) gives every peer the SAME sum, including the rows
     * after it. Adding id (unique, in insertion order) makes every row's position distinct.
     *
     * CAST(... AS SIGNED): MySQL's SUM returns a DECIMAL; SIGNED makes it a BIGINT → Long.
     * The newest-first ORDER BY and Spring's LIMIT/OFFSET apply after the window, so page 2
     * still shows correct balances.
     */
    @Query(nativeQuery = true,
           value = """
            SELECT h.id, h.createdAt, h.reason, h.changeQty, h.balance, h.orderId, h.orderNumber, h.note
            FROM (
                SELECT m.id,
                       m.created_at   AS createdAt,
                       m.reason,
                       m.change_qty   AS changeQty,
                       CAST(SUM(m.change_qty) OVER (ORDER BY m.created_at, m.id) AS SIGNED) AS balance,
                       m.order_id     AS orderId,
                       o.order_number AS orderNumber,
                       m.note
                FROM stock_movements m
                LEFT JOIN orders o ON o.id = m.order_id
                WHERE m.product_id = :productId
            ) h
            WHERE (:reason IS NULL OR h.reason = :reason)
            ORDER BY h.createdAt DESC, h.id DESC
            """,
           countQuery = """
            SELECT COUNT(*) FROM stock_movements m
            WHERE m.product_id = :productId
              AND (:reason IS NULL OR m.reason = :reason)
            """)
    Page<MovementHistoryRow> findHistory(@Param("productId") Integer productId,
                                         @Param("reason") String reason,
                                         Pageable pageable);
}
