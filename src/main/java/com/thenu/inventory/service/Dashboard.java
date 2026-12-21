package com.thenu.inventory.service;

import java.time.LocalDate;

/**
 * Everything the dashboard's KPI cards show, read in one transaction (DashboardService.load).
 *
 * today            : "today" according to the application Clock
 * todayOrders      : 本日の受注 (cancelled excluded)
 * monthOrders      : 今月の受注 (cancelled excluded)
 * awaitingShipment : 出荷待ち = orders still 受付
 * overdue          : of those, how many are past their 希望納期 (納期遅れ)
 * stock            : 在庫切れ / 要発注 counts (the same query as 在庫一覧)
 */
public record Dashboard(LocalDate today,
                        OrderStats todayOrders,
                        OrderStats monthOrders,
                        long awaitingShipment,
                        long overdue,
                        StockSummary stock) {

    // For the card links: the order list filters by an INCLUSIVE dateTo
    public LocalDate monthStart() {
        return today.withDayOfMonth(1);
    }

    public LocalDate monthEnd() {
        return today.withDayOfMonth(today.lengthOfMonth());
    }
}
