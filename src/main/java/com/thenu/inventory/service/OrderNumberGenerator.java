package com.thenu.inventory.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 受注番号の採番 (order numbering): ORD-yyyyMMdd-NNNN, starting at 0001 each day.
 *
 * Uses a counter table (V3, order_number_counters) instead of "highest existing number + 1":
 * two orders placed at the same moment would both read the same highest number,
 * and the second would fail on the UNIQUE constraint.
 *
 * The INSERT ... ON DUPLICATE KEY UPDATE creates or increments today's row in one
 * statement and keeps that row locked until the order transaction ends, so other
 * orders wait their turn. If the order rolls back, the increment rolls back too:
 * numbers have no gaps.
 *
 * Must be called inside a transaction (OrderService.placeOrder). JdbcTemplate joins
 * the same transaction and database connection as JPA.
 */
@Component
public class OrderNumberGenerator {

    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE; // 20261221

    private final JdbcTemplate jdbc;

    public OrderNumberGenerator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String next(LocalDate date) {
        jdbc.update("""
                INSERT INTO order_number_counters (order_date, last_number) VALUES (?, 1)
                ON DUPLICATE KEY UPDATE last_number = last_number + 1
                """, date);
        Integer number = jdbc.queryForObject(
                "SELECT last_number FROM order_number_counters WHERE order_date = ?", Integer.class, date);
        return "ORD-" + date.format(DATE) + "-" + String.format("%04d", number);
    }
}
