package com.thenu.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.exception.InactiveCustomerException;
import com.thenu.inventory.exception.InactiveProductException;
import com.thenu.inventory.exception.InsufficientStockException;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * Integration test for OrderService against the real MySQL database (seed data from V2).
 *
 * IMPORTANT: this class is deliberately NOT @Transactional.
 * A test transaction would make placeOrder() join it instead of running its own,
 * hiding the real commit/rollback behaviour this test exists to check.
 * Instead:
 *   - every check reads the database again with JdbcTemplate (fresh SQL, not cached Java objects)
 *   - @AfterEach puts the database back (DatabaseSnapshot)
 */
@SpringBootTest
@DisplayName("OrderService 受注登録")
class OrderServiceTest {

    // Seed data ids (V2__seed_data.sql)
    private static final int CUSTOMER_TEST_KOGYO = 2;      // 有限会社テスト工業 (active)
    private static final int CUSTOMER_HIKARI = 5;          // 合同会社ひかり設計 (inactive)
    private static final int PEN_BLACK = 1;                // ¥120, 10%
    private static final int ERASER = 4;                   // ¥100, 10%
    private static final int GREEN_TEA = 10;               // ¥2,400, 8%, little stock
    private static final int GARBAGE_BAGS = 15;            // inactive (廃番)

    @Autowired
    private OrderService orderService;

    @Autowired
    private JdbcTemplate jdbc;

    private DatabaseSnapshot snapshot;

    // Stock at the start of each test. The tests compare against these instead of the
    // seed values, so orders placed in the app during development don't break them.
    private int penBefore;
    private int eraserBefore;
    private int teaBefore;

    @BeforeEach
    void rememberDatabaseState() {
        snapshot = DatabaseSnapshot.take(jdbc);
        penBefore = stockOf(PEN_BLACK);
        eraserBefore = stockOf(ERASER);
        teaBefore = stockOf(GREEN_TEA);
    }

    @AfterEach
    void restoreDatabaseState() {
        snapshot.restore();
    }

    // ---------- success ----------

    @Test
    @DisplayName("受注登録: 受注・明細・在庫・入出庫履歴がすべて保存される")
    void placeOrder_savesOrderItemsStockAndMovements() {
        OrderForm form = form(CUSTOMER_TEST_KOGYO,
                line(PEN_BLACK, 10),
                new OrderLineForm(),            // a blank row on the screen: ignored
                line(GREEN_TEA, 1));
        form.setCustomerPoNumber("ＰＯ－１２３");  // full-width: normalized by the form

        Order order = orderService.placeOrder(form);

        // The order row, read back from the database
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", order.getId());
        assertThat((String) row.get("order_number")).startsWith(todayPrefix());
        assertThat(row.get("status")).isEqualTo("RECEIVED");
        assertThat(row.get("subtotal")).isEqualTo(3600);    // 1,200 + 2,400
        assertThat(row.get("tax_amount")).isEqualTo(312);   // 120 (10%) + 192 (8%)
        assertThat(row.get("total")).isEqualTo(3912);
        assertThat(row.get("customer_po_number")).isEqualTo("PO-123");
        // Shipping address copied from the customer
        assertThat(row.get("ship_postal_code")).isEqualTo("530-0001");
        assertThat(row.get("ship_contact_name")).isEqualTo("佐藤 花子");

        // Items: the price and tax rate were copied from the products
        List<Map<String, Object>> items = jdbc.queryForList(
                "SELECT product_id, quantity, unit_price, tax_rate FROM order_items WHERE order_id = ? ORDER BY id",
                order.getId());
        assertThat(items).hasSize(2);
        assertThat(items.get(0)).containsEntry("unit_price", 120).containsEntry("quantity", 10);
        assertThat(((Number) items.get(1).get("tax_rate")).intValue()).isEqualTo(8);

        // Stock taken out
        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore - 10);
        assertThat(stockOf(GREEN_TEA)).isEqualTo(teaBefore - 1);

        // One ORDER movement per line, linked to the order
        List<Map<String, Object>> movements = jdbc.queryForList(
                "SELECT product_id, change_qty, reason FROM stock_movements WHERE order_id = ? ORDER BY product_id",
                order.getId());
        assertThat(movements).hasSize(2);
        assertThat(movements.get(0)).containsEntry("change_qty", -10).containsEntry("reason", "ORDER");
        assertThat(movements.get(1)).containsEntry("change_qty", -1);

        // Every product's stock still equals the sum of its movements (the check query from V2)
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();
    }

    @Test
    @DisplayName("受注番号: その日の連番になる（-0001, -0002）")
    void orderNumbersAreSequentialPerDay() {
        Order first = orderService.placeOrder(form(CUSTOMER_TEST_KOGYO, line(PEN_BLACK, 1)));
        Order second = orderService.placeOrder(form(CUSTOMER_TEST_KOGYO, line(PEN_BLACK, 1)));

        assertThat(first.getOrderNumber()).startsWith(todayPrefix());
        assertThat(sequenceOf(second)).isEqualTo(sequenceOf(first) + 1);
    }

    // ---------- rollback ----------

    @Test
    @DisplayName("在庫不足: 3行目で失敗したら1・2行目の在庫も含めてすべてロールバックされる")
    void insufficientStockOnLastLine_rollsBackEverything() {
        int ordersBefore = count("orders");
        int itemsBefore = count("order_items");
        int movementsBefore = count("stock_movements");

        OrderForm form = form(CUSTOMER_TEST_KOGYO,
                line(PEN_BLACK, 1),                 // OK
                line(ERASER, 1),                    // OK
                line(GREEN_TEA, teaBefore + 1));    // FAILS: one more than in stock

        assertThatThrownBy(() -> orderService.placeOrder(form))
                .isInstanceOf(InsufficientStockException.class);

        // The first two lines had already reduced stock in memory; the rollback undid it
        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore);
        assertThat(stockOf(ERASER)).isEqualTo(eraserBefore);
        assertThat(stockOf(GREEN_TEA)).isEqualTo(teaBefore);
        // and nothing was written
        assertThat(count("orders")).isEqualTo(ordersBefore);
        assertThat(count("order_items")).isEqualTo(itemsBefore);
        assertThat(count("stock_movements")).isEqualTo(movementsBefore);
    }

    // ---------- refused orders ----------

    @Test
    @DisplayName("無効な顧客には受注できない")
    void inactiveCustomerIsRefused() {
        int ordersBefore = count("orders");

        assertThatThrownBy(() -> orderService.placeOrder(form(CUSTOMER_HIKARI, line(PEN_BLACK, 1))))
                .isInstanceOf(InactiveCustomerException.class);

        assertThat(count("orders")).isEqualTo(ordersBefore);
        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore);
    }

    @Test
    @DisplayName("無効な商品は受注できない")
    void inactiveProductIsRefused() {
        assertThatThrownBy(() -> orderService.placeOrder(
                form(CUSTOMER_TEST_KOGYO, line(PEN_BLACK, 1), line(GARBAGE_BAGS, 1))))
                .isInstanceOf(InactiveProductException.class);

        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore);
    }

    // ---------- helpers ----------

    private static OrderForm form(int customerId, OrderLineForm... lines) {
        OrderForm form = new OrderForm();
        form.setCustomerId(customerId);
        form.setLines(new java.util.ArrayList<>(List.of(lines)));
        return form;
    }

    private static OrderLineForm line(int productId, int quantity) {
        return new OrderLineForm(productId, quantity);
    }

    private static String todayPrefix() {
        return "ORD-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "-";
    }

    private static int sequenceOf(Order order) {
        String number = order.getOrderNumber();
        return Integer.parseInt(number.substring(number.lastIndexOf('-') + 1));
    }

    private int stockOf(int productId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM products WHERE id = ?", Integer.class, productId);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

}
