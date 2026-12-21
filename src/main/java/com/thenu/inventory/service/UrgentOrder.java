package com.thenu.inventory.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import com.thenu.inventory.entity.Order;

/**
 * A 出荷待ち order as the dashboard shows it, with its due-date status.
 *
 * Why not a method on Order? 「3日遅れ」 depends on TODAY, and the entity doesn't know what day
 * it is. This record gets "today" from DashboardService (the Clock), so tests can fix the date.
 */
public record UrgentOrder(Order order, LocalDate today) {

    public enum Due { NONE, OVERDUE, TODAY, TOMORROW, LATER }

    public Due due() {
        LocalDate requested = order.getRequestedDeliveryDate();
        if (requested == null) {
            return Due.NONE;
        }
        long days = ChronoUnit.DAYS.between(today, requested);
        if (days < 0) {
            return Due.OVERDUE;
        }
        if (days == 0) {
            return Due.TODAY;
        }
        return days == 1 ? Due.TOMORROW : Due.LATER;
    }

    // How many days past the 希望納期 (0 unless overdue)
    public long daysLate() {
        return due() == Due.OVERDUE ? ChronoUnit.DAYS.between(order.getRequestedDeliveryDate(), today) : 0;
    }

    public boolean isOverdue() {
        return due() == Due.OVERDUE;
    }
}
