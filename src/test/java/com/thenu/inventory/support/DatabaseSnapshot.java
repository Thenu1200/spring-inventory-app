package com.thenu.inventory.support;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * For integration tests that let the service commit for real (no test transaction):
 * take() remembers the state before the test, restore() puts it back afterwards.
 *
 * Restores: new orders (and their items, by ON DELETE CASCADE), new stock movements,
 * every product's stock, and the order number counters.
 */
public final class DatabaseSnapshot {

    private final JdbcTemplate jdbc;
    private final int maxOrderId;
    private final int maxMovementId;
    private final List<Map<String, Object>> stock;
    private final List<Map<String, Object>> counters;

    private DatabaseSnapshot(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.maxOrderId = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM orders", Integer.class);
        this.maxMovementId = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM stock_movements", Integer.class);
        this.stock = jdbc.queryForList("SELECT id, stock_quantity FROM products");
        this.counters = jdbc.queryForList("SELECT order_date, last_number FROM order_number_counters");
    }

    public static DatabaseSnapshot take(JdbcTemplate jdbc) {
        return new DatabaseSnapshot(jdbc);
    }

    public void restore() {
        jdbc.update("DELETE FROM stock_movements WHERE id > ?", maxMovementId);
        jdbc.update("DELETE FROM orders WHERE id > ?", maxOrderId);
        for (Map<String, Object> row : stock) {
            jdbc.update("UPDATE products SET stock_quantity = ? WHERE id = ?", row.get("stock_quantity"), row.get("id"));
        }
        jdbc.update("DELETE FROM order_number_counters");
        for (Map<String, Object> row : counters) {
            jdbc.update("INSERT INTO order_number_counters (order_date, last_number) VALUES (?, ?)",
                    row.get("order_date"), row.get("last_number"));
        }
    }

    // Products whose stock doesn't equal the sum of their movements (the check query from V2).
    // Should always be empty.
    public static List<Map<String, Object>> productsWhereStockDoesNotMatchHistory(JdbcTemplate jdbc) {
        return jdbc.queryForList("""
                SELECT p.id
                FROM products p
                LEFT JOIN stock_movements m ON m.product_id = p.id
                GROUP BY p.id, p.stock_quantity
                HAVING p.stock_quantity <> COALESCE(SUM(m.change_qty), 0)
                """);
    }
}
