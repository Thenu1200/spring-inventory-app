package com.thenu.inventory.service;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.thenu.inventory.entity.enums.OrderStatus;
import com.thenu.inventory.repository.OrderRepository;

/**
 * ダッシュボード: read-only figures for the home screen.
 *
 * - Every figure is counted by the database (COUNT / SUM), never by loading orders into Java.
 * - "Today" comes from the Clock bean, so tests can fix the date.
 * - One read-only transaction for all the queries: with MySQL's default isolation
 *   (REPEATABLE READ) they all read the same snapshot, so the cards can't contradict
 *   each other even if an order is placed while the page is being built.
 */
@Service
@Transactional(readOnly = true)
public class DashboardService {

    private final OrderRepository orderRepository;
    private final StockService stockService;
    private final Clock clock;

    public DashboardService(OrderRepository orderRepository, StockService stockService, Clock clock) {
        this.orderRepository = orderRepository;
        this.stockService = stockService;
        this.clock = clock;
    }

    public Dashboard load() {
        LocalDate today = LocalDate.now(clock);
        LocalDate monthStart = today.withDayOfMonth(1);

        // Half-open ranges: [start 00:00, next start 00:00)
        OrderStats todayOrders = orderRepository.statsBetween(
                today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        OrderStats monthOrders = orderRepository.statsBetween(
                monthStart.atStartOfDay(), monthStart.plusMonths(1).atStartOfDay());

        return new Dashboard(today,
                todayOrders,
                monthOrders,
                orderRepository.countByStatus(OrderStatus.RECEIVED),
                orderRepository.countOverdue(today),
                stockService.summary());
    }
}
