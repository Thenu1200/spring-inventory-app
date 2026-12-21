package com.thenu.inventory.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.thenu.inventory.entity.Product;
import com.thenu.inventory.entity.enums.OrderStatus;
import com.thenu.inventory.form.StockSearchForm;
import com.thenu.inventory.repository.OrderRepository;

/**
 * ダッシュボード: read-only figures and to-do lists for the home screen.
 *
 * - Every figure is counted by the database (COUNT / SUM), never by loading orders into Java.
 * - "Today" comes from the Clock bean, so tests can fix the date.
 * - One read-only transaction for all the queries: with MySQL's default isolation
 *   (REPEATABLE READ) they all read the same snapshot, so the cards and the lists can't
 *   contradict each other even if an order is placed while the page is being built.
 * - The lists show at most LIST_SIZE rows; each links to its full list.
 */
@Service
@Transactional(readOnly = true)
public class DashboardService {

    public static final int LIST_SIZE = 5;
    public static final int CHART_DAYS = 14;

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
        PageRequest top = PageRequest.of(0, LIST_SIZE);

        // Half-open ranges: [start 00:00, next start 00:00)
        OrderStats todayOrders = orderRepository.statsBetween(
                today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        OrderStats monthOrders = orderRepository.statsBetween(
                monthStart.atStartOfDay(), monthStart.plusMonths(1).atStartOfDay());

        List<UrgentOrder> awaiting = orderRepository.findAwaitingShipment(top).stream()
                .map(order -> new UrgentOrder(order, today))
                .toList();

        // 要発注: the SAME query as 在庫一覧 (lowOnly), so the stock rule exists only once
        StockSearchForm lowOnly = new StockSearchForm();
        lowOnly.setLowOnly(true);
        List<Product> reorder = stockService.search(lowOnly, top).getContent();

        return new Dashboard(today,
                todayOrders,
                monthOrders,
                orderRepository.countByStatus(OrderStatus.RECEIVED),
                orderRepository.countOverdue(today),
                stockService.summary(),
                awaiting,
                reorder,
                orderRepository.findRecent(top),
                salesChart(today));
    }

    /**
     * The last CHART_DAYS days including today, in date order, with 0 on days without orders.
     * The query only returns days that HAVE orders; without this loop the chart would jump
     * from 12/8 straight to 12/12, and an empty day would look like a missing one.
     */
    private SalesChart salesChart(LocalDate today) {
        LocalDate first = today.minusDays(CHART_DAYS - 1);
        Map<LocalDate, DailySales> byDay = orderRepository
                .dailySales(first.atStartOfDay(), today.plusDays(1).atStartOfDay())
                .stream()
                .collect(Collectors.toMap(DailySales::day, Function.identity()));

        List<DailySales> days = first.datesUntil(today.plusDays(1))
                .map(day -> byDay.getOrDefault(day, DailySales.none(day)))
                .toList();
        return new SalesChart(days);
    }
}
