package com.thenu.inventory.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.thenu.inventory.entity.Order;

// No OrderItemRepository: items are saved and deleted through Order (cascade = ALL).
// Order numbers come from OrderNumberGenerator (the order_number_counters table).
public interface OrderRepository extends JpaRepository<Order, Integer> {
}
