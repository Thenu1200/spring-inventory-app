package com.thenu.inventory.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.entity.enums.OrderStatus;
import com.thenu.inventory.service.DailySales;
import com.thenu.inventory.service.OrderStats;

import jakarta.persistence.LockModeType;

// No OrderItemRepository: items are saved and deleted through Order (cascade = ALL).
// Order numbers come from OrderNumberGenerator (the order_number_counters table).
public interface OrderRepository extends JpaRepository<Order, Integer> {

    /**
     * 受注一覧: one page of orders, newest first, with their customers.
     *
     * JOIN FETCH o.customer: the customer is loaded in the SAME query. Without it, showing
     * the company name on each row would run one more query per row (the N+1 problem);
     * with open-in-view: false it throws LazyInitializationException instead.
     *
     * Only the to-one relation (customer) is fetched. Fetching o.items here would give several
     * rows per order, and Hibernate would then page in memory after loading EVERY order.
     *
     * countQuery: for 「全N件」. Spring can't derive a COUNT from a query with JOIN FETCH.
     * Each filter is optional: (:param IS NULL OR ...) switches it off when the param is null.
     */
    @Query(value = """
            SELECT o FROM Order o
            JOIN FETCH o.customer c
            WHERE (:status IS NULL OR o.status = :status)
              AND (:keyword IS NULL
                   OR o.orderNumber LIKE CONCAT(:keyword, '%')
                   OR c.companyName LIKE CONCAT('%', :keyword, '%')
                   OR c.companyNameKana LIKE CONCAT(:keyword, '%'))
              AND (:orderedFrom IS NULL OR o.orderDate >= :orderedFrom)
              AND (:orderedBefore IS NULL OR o.orderDate < :orderedBefore)
            ORDER BY o.orderDate DESC, o.id DESC
            """,
           countQuery = """
            SELECT COUNT(o) FROM Order o
            JOIN o.customer c
            WHERE (:status IS NULL OR o.status = :status)
              AND (:keyword IS NULL
                   OR o.orderNumber LIKE CONCAT(:keyword, '%')
                   OR c.companyName LIKE CONCAT('%', :keyword, '%')
                   OR c.companyNameKana LIKE CONCAT(:keyword, '%'))
              AND (:orderedFrom IS NULL OR o.orderDate >= :orderedFrom)
              AND (:orderedBefore IS NULL OR o.orderDate < :orderedBefore)
            """)
    Page<Order> search(@Param("status") OrderStatus status,
                       @Param("keyword") String keyword,
                       @Param("orderedFrom") LocalDateTime orderedFrom,
                       @Param("orderedBefore") LocalDateTime orderedBefore,
                       Pageable pageable);

    /**
     * 受注詳細: one order with everything the detail page shows, in ONE query:
     * the customer, the items, and each item's product.
     * Fetching a collection (o.items) is fine here: there is one order and no paging.
     */
    @Query("""
            SELECT o FROM Order o
            JOIN FETCH o.customer
            JOIN FETCH o.items i
            JOIN FETCH i.product
            WHERE o.id = :id
            """)
    Optional<Order> findDetailById(@Param("id") Integer id);

    /**
     * For 出荷 / キャンセル: the order row with a row lock (SELECT ... FOR UPDATE).
     * A second request for the same order waits here until the first commits, then reads
     * the NEW status. Without the lock, two cancels at once could both see 受付 and
     * return the stock twice (二重キャンセル).
     * The items are loaded afterwards (lazily, inside the same transaction).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Integer id);

    // ---------- ダッシュボード (dashboard): each query returns ONE row, counted by the database ----------

    /**
     * Orders placed in [from, before) and their 受注金額（税抜）, cancelled orders excluded.
     * Half-open range, like the order list: "today" = [today 00:00, tomorrow 00:00), so an order
     * at 23:59:59 counts and one at midnight belongs to the next day.
     * COALESCE(..., 0L): SUM over no rows is NULL; 0L keeps the type Long for the record.
     */
    @Query("""
            SELECT new com.thenu.inventory.service.OrderStats(COUNT(o), COALESCE(SUM(o.subtotal), 0L))
            FROM Order o
            WHERE o.status <> com.thenu.inventory.entity.enums.OrderStatus.CANCELLED
              AND o.orderDate >= :from
              AND o.orderDate < :before
            """)
    OrderStats statsBetween(@Param("from") LocalDateTime from, @Param("before") LocalDateTime before);

    // 出荷待ち: derived from the method name → SELECT COUNT(*) ... WHERE status = ?
    long countByStatus(OrderStatus status);

    // 納期遅れ: still 受付, and the requested delivery date has passed (orders without one never are)
    @Query("""
            SELECT COUNT(o) FROM Order o
            WHERE o.status = com.thenu.inventory.entity.enums.OrderStatus.RECEIVED
              AND o.requestedDeliveryDate < :today
            """)
    long countOverdue(@Param("today") LocalDate today);

    /**
     * 出荷待ち, most urgent first: overdue (oldest 希望納期 first) → due today → later → no date LAST.
     * MySQL sorts NULL first in ASC order, so the CASE puts orders without a date at the end
     * (otherwise they would jump above the overdue ones).
     * Returns a List, not a Page: the Pageable only adds LIMIT, and no COUNT query runs.
     * JOIN FETCH: the company name is on every row, without one extra query per order (N+1).
     */
    @Query("""
            SELECT o FROM Order o JOIN FETCH o.customer
            WHERE o.status = com.thenu.inventory.entity.enums.OrderStatus.RECEIVED
            ORDER BY CASE WHEN o.requestedDeliveryDate IS NULL THEN 1 ELSE 0 END,
                     o.requestedDeliveryDate, o.orderDate, o.id
            """)
    List<Order> findAwaitingShipment(Pageable pageable);

    // 最近の受注: the newest orders of any status (List + Pageable = LIMIT without COUNT)
    @Query("SELECT o FROM Order o JOIN FETCH o.customer ORDER BY o.orderDate DESC, o.id DESC")
    List<Order> findRecent(Pageable pageable);

    /**
     * 受注金額の推移: one row per day that HAS orders in [from, before), cancelled excluded.
     * Days without orders are missing here; DashboardService fills them in with 0.
     * CAST(... AS LocalDate) becomes MySQL's DATE(). The WHERE compares order_date itself,
     * not DATE(order_date), so an index on order_date can still be used.
     */
    @Query("""
            SELECT new com.thenu.inventory.service.DailySales(
                       CAST(o.orderDate AS LocalDate), COUNT(o), COALESCE(SUM(o.subtotal), 0L))
            FROM Order o
            WHERE o.status <> com.thenu.inventory.entity.enums.OrderStatus.CANCELLED
              AND o.orderDate >= :from
              AND o.orderDate < :before
            GROUP BY CAST(o.orderDate AS LocalDate)
            """)
    List<DailySales> dailySales(@Param("from") LocalDateTime from, @Param("before") LocalDateTime before);
}
