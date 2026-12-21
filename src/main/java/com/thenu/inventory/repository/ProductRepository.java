package com.thenu.inventory.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import com.thenu.inventory.entity.Product;
import com.thenu.inventory.service.StockSummary;

public interface ProductRepository extends JpaRepository<Product, Integer> {
    @Query("SELECT p FROM Product p JOIN FETCH p.category ORDER BY p.id")
    List<Product> findAllWithCategory();

    // For the order screen: only products that can be sold, grouped by category, in kana order
    @Query("SELECT p FROM Product p JOIN FETCH p.category c WHERE p.isActive = true ORDER BY c.id, p.nameKana")
    List<Product> findActiveWithCategory();

    boolean existsBySku(String sku); // for create

    boolean existsBySkuAndIdNot(String sku, Integer id); // for update

    // SELECT ... FOR UPDATE (悲観ロック / pessimistic lock).
    // The row stays locked until the current transaction commits or rolls back;
    // another transaction that asks for the same row WAITS, then reads the updated stock.
    // Used when placing an order, so two orders can't both take the last item.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Integer id);

    /**
     * 在庫一覧: one page of ACTIVE products with their category (JOIN FETCH, no N+1),
     * most urgent first: 在庫切れ, then 要発注, then 適正, each in category and kana order.
     *
     * The stock-level rule is written here in SQL as well as in Product.getStockLevel(),
     * because the database must filter and sort by it (Java can't sort a page it hasn't loaded).
     * "p.stockQuantity <= p.reorderLevel" compares two columns of the same row, which a
     * derived method name (findBy...) can't express, so this needs @Query.
     *
     * keyword: SKU (case-insensitive: SKUs are stored in capitals and the collation is
     * case-sensitive, so the keyword is upper-cased for the SKU only), name (anywhere), フリガナ (prefix).
     */
    @Query(value = """
            SELECT p FROM Product p
            JOIN FETCH p.category c
            WHERE p.isActive = true
              AND (:categoryId IS NULL OR c.id = :categoryId)
              AND (:keyword IS NULL
                   OR p.sku LIKE CONCAT(UPPER(:keyword), '%')
                   OR p.name LIKE CONCAT('%', :keyword, '%')
                   OR p.nameKana LIKE CONCAT(:keyword, '%'))
              AND (:lowOnly = false OR p.stockQuantity <= p.reorderLevel)
            ORDER BY CASE WHEN p.stockQuantity = 0 THEN 0
                          WHEN p.stockQuantity <= p.reorderLevel THEN 1
                          ELSE 2 END,
                     c.id, p.nameKana, p.id
            """,
           countQuery = """
            SELECT COUNT(p) FROM Product p
            JOIN p.category c
            WHERE p.isActive = true
              AND (:categoryId IS NULL OR c.id = :categoryId)
              AND (:keyword IS NULL
                   OR p.sku LIKE CONCAT(UPPER(:keyword), '%')
                   OR p.name LIKE CONCAT('%', :keyword, '%')
                   OR p.nameKana LIKE CONCAT(:keyword, '%'))
              AND (:lowOnly = false OR p.stockQuantity <= p.reorderLevel)
            """)
    Page<Product> searchStock(@Param("categoryId") Integer categoryId,
                              @Param("keyword") String keyword,
                              @Param("lowOnly") boolean lowOnly,
                              Pageable pageable);

    /**
     * 在庫切れ / 要発注 counts over ALL active products, in ONE query (the dashboard will reuse it).
     * SUM(CASE ...) counts the rows that match each rule; COALESCE turns "no products" (NULL) into 0.
     * SELECT new ...: JPQL builds the record directly, no Object[] to unpack.
     */
    @Query("""
            SELECT new com.thenu.inventory.service.StockSummary(
                COALESCE(SUM(CASE WHEN p.stockQuantity = 0 THEN 1 ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN p.stockQuantity > 0 AND p.stockQuantity <= p.reorderLevel
                                  THEN 1 ELSE 0 END), 0))
            FROM Product p
            WHERE p.isActive = true
            """)
    StockSummary stockSummary();
}
