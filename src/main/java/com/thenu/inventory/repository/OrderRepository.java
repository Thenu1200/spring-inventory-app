package com.thenu.inventory.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.thenu.inventory.entity.Order;

// No OrderItemRepository: items are saved and deleted through Order (cascade = ALL)
public interface OrderRepository extends JpaRepository<Order, Integer> {

    // The highest order number with a given prefix, e.g. "ORD-20261221-".
    // Used to number the next order. The highest, not a count: a count would
    // reuse a number if an order were ever deleted.
    Optional<Order> findTopByOrderNumberStartingWithOrderByOrderNumberDesc(String prefix);
}
