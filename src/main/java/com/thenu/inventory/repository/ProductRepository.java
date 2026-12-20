package com.thenu.inventory.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import com.thenu.inventory.entity.Product;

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
}
