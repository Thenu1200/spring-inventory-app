package com.thenu.inventory.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.thenu.inventory.entity.StockMovement;

public interface StockMovementRepository extends JpaRepository<StockMovement, Integer> {
}
