package com.thenu.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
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
import com.thenu.inventory.exception.IllegalOrderStatusException;
import com.thenu.inventory.exception.OrderNotFoundException;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * 出荷・キャンセル against the real MySQL database.
 * Each test places its own fresh order (ペン×10 + 緑茶×1), so it never depends on
 * the seed orders or on orders placed by hand in the app.
 * Not @Transactional, like OrderServiceTest; DatabaseSnapshot cleans up.
 */
@SpringBootTest
@DisplayName("OrderService 出荷・キャンセル")
class OrderStatusServiceTest {

    private static final int CUSTOMER_TEST_KOGYO = 2;
    private static final int PEN_BLACK = 1;      // ¥120, 10%
    private static final int GREEN_TEA = 10;     // ¥2,400, 8%

    @Autowired
    private OrderService orderService;

    @Autowired
    private JdbcTemplate jdbc;

    private DatabaseSnapshot snapshot;
    private int penBefore;
    private int teaBefore;
    private Order order;

    @BeforeEach
    void placeAnOrder() {
        snapshot = DatabaseSnapshot.take(jdbc);
        penBefore = stockOf(PEN_BLACK);
        teaBefore = stockOf(GREEN_TEA);
        order = orderService.placeOrder(form(line(PEN_BLACK, 10), line(GREEN_TEA, 1)));
    }

    @AfterEach
    void restoreDatabaseState() {
        snapshot.restore();
    }

    // ---------- 出荷 ----------

    @Test
    @DisplayName("出荷: 状態だけが出荷済になり、在庫は変わらない（受注時に引当済み）")
    void ship_changesStatusOnly() {
        orderService.ship(order.getId());

        assertThat(statusOf(order)).isEqualTo("SHIPPED");
        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore - 10);
        assertThat(stockOf(GREEN_TEA)).isEqualTo(teaBefore - 1);
        assertThat(movementsOf(order)).extracting(m -> m.get("reason")).containsOnly("ORDER");
    }

    // ---------- キャンセル ----------

    @Test
    @DisplayName("キャンセル: 在庫が戻り、CANCEL履歴が追加され、金額は記録として残る")
    void cancel_returnsStockAndRecordsMovements() {
        orderService.cancel(order.getId());

        assertThat(statusOf(order)).isEqualTo("CANCELLED");
        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore);
        assertThat(stockOf(GREEN_TEA)).isEqualTo(teaBefore);

        // Append-only history: the 2 ORDER movements stay, 2 CANCEL movements are added
        List<Map<String, Object>> movements = movementsOf(order);
        assertThat(movements).hasSize(4);
        assertThat(movements).filteredOn(m -> "CANCEL".equals(m.get("reason")))
                .extracting(m -> m.get("product_id") + ":" + m.get("change_qty"))
                .containsExactlyInAnyOrder(PEN_BLACK + ":10", GREEN_TEA + ":1");
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();

        // The amounts are not erased
        assertThat(jdbc.queryForObject("SELECT total FROM orders WHERE id = ?", Integer.class, order.getId()))
                .isEqualTo(3912);
    }

    @Test
    @DisplayName("二重キャンセル: 2回目はエラーになり、在庫は1回分しか戻らない")
    void cancelTwice_stockReturnedOnce() {
        orderService.cancel(order.getId());

        assertThatThrownBy(() -> orderService.cancel(order.getId()))
                .isInstanceOf(IllegalOrderStatusException.class);

        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore);
        assertThat(movementsOf(order)).filteredOn(m -> "CANCEL".equals(m.get("reason"))).hasSize(2);
    }

    @Test
    @DisplayName("出荷済の受注はキャンセルできない（在庫も変わらない）")
    void cancelAfterShip_isRefused() {
        orderService.ship(order.getId());

        assertThatThrownBy(() -> orderService.cancel(order.getId()))
                .isInstanceOf(IllegalOrderStatusException.class);

        assertThat(statusOf(order)).isEqualTo("SHIPPED");
        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore - 10);
        assertThat(movementsOf(order)).hasSize(2);
    }

    @Test
    @DisplayName("キャンセル済の受注は出荷できない")
    void shipAfterCancel_isRefused() {
        orderService.cancel(order.getId());

        assertThatThrownBy(() -> orderService.ship(order.getId()))
                .isInstanceOf(IllegalOrderStatusException.class);
        assertThat(statusOf(order)).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("受注後に廃番（無効）になった商品も、キャンセルで在庫が戻る")
    void cancel_returnsStockOfProductDeactivatedSinceTheOrder() {
        jdbc.update("UPDATE products SET is_active = FALSE WHERE id = ?", PEN_BLACK);
        try {
            orderService.cancel(order.getId());
            assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore);
        } finally {
            jdbc.update("UPDATE products SET is_active = TRUE WHERE id = ?", PEN_BLACK);  // DatabaseSnapshot doesn't restore this
        }
    }

    @Test
    @DisplayName("存在しない受注IDはOrderNotFoundException")
    void unknownOrder_notFound() {
        assertThatThrownBy(() -> orderService.cancel(999_999)).isInstanceOf(OrderNotFoundException.class);
        assertThatThrownBy(() -> orderService.ship(999_999)).isInstanceOf(OrderNotFoundException.class);
    }

    // ---------- helpers ----------

    private static OrderForm form(OrderLineForm... lines) {
        OrderForm form = new OrderForm();
        form.setCustomerId(CUSTOMER_TEST_KOGYO);
        form.setLines(new ArrayList<>(List.of(lines)));
        return form;
    }

    private static OrderLineForm line(int productId, int quantity) {
        return new OrderLineForm(productId, quantity);
    }

    private int stockOf(int productId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM products WHERE id = ?", Integer.class, productId);
    }

    private String statusOf(Order o) {
        return jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, o.getId());
    }

    private List<Map<String, Object>> movementsOf(Order o) {
        return jdbc.queryForList(
                "SELECT product_id, change_qty, reason FROM stock_movements WHERE order_id = ? ORDER BY id", o.getId());
    }
}
