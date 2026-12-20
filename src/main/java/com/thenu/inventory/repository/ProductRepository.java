package com.thenu.inventory.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.thenu.inventory.entity.Product;

public interface ProductRepository extends JpaRepository<Product, Integer> {
    @Query("SELECT p FROM Product p JOIN FETCH p.category ORDER BY p.id")
    List<Product> findAllWithCategory();

    boolean existsBySku(String sku); // for create

    boolean existsBySkuAndIdNot(String sku, Integer id); // for update

    


}
