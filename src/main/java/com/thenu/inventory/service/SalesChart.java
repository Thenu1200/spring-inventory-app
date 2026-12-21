package com.thenu.inventory.service;

import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * 受注金額の推移: every day of the period, oldest first, 0 on days without orders.
 * The server prepares everything the chart needs; dashboard-chart.js only draws it.
 */
public record SalesChart(List<DailySales> days) {

    private static final DateTimeFormatter LABEL = DateTimeFormatter.ofPattern("M/d(E)", Locale.JAPANESE);

    // "12/8(月)"
    public List<String> labels() {
        return days.stream().map(d -> d.day().format(LABEL)).toList();
    }

    public List<Long> amounts() {
        return days.stream().map(DailySales::amount).toList();
    }

    // 土日 are drawn lighter: B2B orders drop at the weekend
    public List<Boolean> weekends() {
        return days.stream()
                .map(d -> d.day().getDayOfWeek() == DayOfWeek.SATURDAY || d.day().getDayOfWeek() == DayOfWeek.SUNDAY)
                .toList();
    }

    public long total() {
        return days.stream().mapToLong(DailySales::amount).sum();
    }

    // 1日平均, rounded to the nearest yen (days without orders count as 0)
    public long average() {
        return days.isEmpty() ? 0 : Math.round((double) total() / days.size());
    }

    public long orderCount() {
        return days.stream().mapToLong(DailySales::count).sum();
    }
}
