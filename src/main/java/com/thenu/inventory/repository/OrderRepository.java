package com.thenu.inventory.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.entity.enums.OrderStatus;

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
}
