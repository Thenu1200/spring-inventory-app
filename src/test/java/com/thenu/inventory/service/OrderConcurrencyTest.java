package com.thenu.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.exception.IllegalOrderStatusException;
import com.thenu.inventory.exception.InsufficientStockException;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * 同時受注のテスト (concurrent orders) against the real MySQL database.
 *
 * Many threads call placeOrder() at the same moment: a CountDownLatch holds them
 * at the start line and releases them together. Each thread gets its own transaction
 * and database connection, exactly like simultaneous requests from different users.
 *
 * Not @Transactional, for the same reason as OrderServiceTest; DatabaseSnapshot cleans up.
 */
@SpringBootTest
@DisplayName("OrderService 同時受注")
class OrderConcurrencyTest {

    private static final int CUSTOMER_TEST_KOGYO = 2;
    private static final int PEN_BLACK = 1;      // plenty of stock
    private static final int STICKY_NOTES = 9;   // plenty of stock
    private static final int GREEN_TEA = 10;     // little stock

    @Autowired
    private OrderService orderService;

    @Autowired
    private JdbcTemplate jdbc;

    private DatabaseSnapshot snapshot;

    @BeforeEach
    void rememberDatabaseState() {
        snapshot = DatabaseSnapshot.take(jdbc);
    }

    @AfterEach
    void restoreDatabaseState() {
        snapshot.restore();
    }

    @Test
    @DisplayName("在庫N個の商品にN+7件同時に注文: N件だけ成功し、在庫は0（売り越しなし）")
    void moreOrdersThanStock_exactlyStockSucceed() throws Exception {
        int stock = stockOf(GREEN_TEA);     // 3 in the seed data
        assertThat(stock).as("this test needs some 緑茶 in stock").isPositive();

        List<Outcome> outcomes = runAtTheSameTime(stock + 7,
                i -> form(line(GREEN_TEA, 1)));

        assertThat(count(outcomes, Outcome.Kind.SUCCESS)).isEqualTo(stock);
        assertThat(count(outcomes, Outcome.Kind.INSUFFICIENT_STOCK)).isEqualTo(7);
        assertThat(count(outcomes, Outcome.Kind.OTHER_ERROR)).isZero();

        assertThat(stockOf(GREEN_TEA)).isZero();
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();
        assertOrderNumbersAreUnique(outcomes);
    }

    @Test
    @DisplayName("同じ2商品を逆の行順で同時に注文してもデッドロックしない")
    void oppositeLineOrder_noDeadlock() throws Exception {
        // Half the orders list ペン then 付箋, the other half 付箋 then ペン.
        // Locked in line order, these would deadlock; locked in id order, they queue up.
        // Both products have far more than 20 in stock, so every order should succeed.
        int penBefore = stockOf(PEN_BLACK);
        int notesBefore = stockOf(STICKY_NOTES);

        List<Outcome> outcomes = runAtTheSameTime(20,
                i -> (i % 2 == 0)
                        ? form(line(PEN_BLACK, 1), line(STICKY_NOTES, 1))
                        : form(line(STICKY_NOTES, 1), line(PEN_BLACK, 1)));

        assertThat(outcomes).allSatisfy(o -> assertThat(o.kind())
                .as("error: %s", o.error())
                .isEqualTo(Outcome.Kind.SUCCESS));
        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore - 20);
        assertThat(stockOf(STICKY_NOTES)).isEqualTo(notesBefore - 20);
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();
        assertOrderNumbersAreUnique(outcomes);
    }

    @Test
    @DisplayName("同じ受注を10人が同時にキャンセル: 1件だけ成功し、在庫は1回分だけ戻る（二重キャンセルなし）")
    void sameOrderCancelledAtOnce_stockReturnedOnce() throws Exception {
        int penBefore = stockOf(PEN_BLACK);
        int notesBefore = stockOf(STICKY_NOTES);
        Order order = orderService.placeOrder(form(line(PEN_BLACK, 10), line(STICKY_NOTES, 5)));

        List<Outcome> outcomes = runTogether(10, i -> orderService.cancel(order.getId()));

        assertThat(outcomes).noneSatisfy(o -> assertThat(o.kind()).isEqualTo(Outcome.Kind.OTHER_ERROR));
        assertThat(count(outcomes, Outcome.Kind.SUCCESS)).isEqualTo(1);
        assertThat(count(outcomes, Outcome.Kind.WRONG_STATUS)).isEqualTo(9);

        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore);           // not penBefore + 90
        assertThat(stockOf(STICKY_NOTES)).isEqualTo(notesBefore);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM stock_movements WHERE order_id = ? AND reason = 'CANCEL'",
                Integer.class, order.getId())).isEqualTo(2);
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();
    }

    @Test
    @DisplayName("キャンセルと新規受注が同じ商品で同時に走ってもデッドロックしない")
    void cancelsAndNewOrdersTogether_noDeadlock() throws Exception {
        int penBefore = stockOf(PEN_BLACK);
        int notesBefore = stockOf(STICKY_NOTES);
        List<Order> toCancel = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            toCancel.add(orderService.placeOrder(form(line(STICKY_NOTES, 1), line(PEN_BLACK, 1))));
        }

        // Even threads cancel one of the 10 orders; odd threads place a new order (the opposite line order)
        List<Outcome> outcomes = runTogether(20, i -> (i % 2 == 0)
                ? orderService.cancel(toCancel.get(i / 2).getId())
                : orderService.placeOrder(form(line(PEN_BLACK, 1), line(STICKY_NOTES, 1))));

        assertThat(outcomes).allSatisfy(o -> assertThat(o.kind())
                .as("error: %s", o.error())
                .isEqualTo(Outcome.Kind.SUCCESS));
        // 10 cancelled (stock back) + 10 new orders still open → 10 of each taken out
        assertThat(stockOf(PEN_BLACK)).isEqualTo(penBefore - 10);
        assertThat(stockOf(STICKY_NOTES)).isEqualTo(notesBefore - 10);
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();
    }

    // ---------- running threads ----------

    private record Outcome(Kind kind, String orderNumber, Throwable error) {
        enum Kind { SUCCESS, INSUFFICIENT_STOCK, WRONG_STATUS, OTHER_ERROR }
    }

    private interface FormFactory {
        OrderForm create(int threadIndex);
    }

    private interface OrderAction {
        Order run(int threadIndex);
    }

    // Starts `threads` threads, lets them all call placeOrder() at once, and collects what happened
    private List<Outcome> runAtTheSameTime(int threads, FormFactory forms) throws Exception {
        return runTogether(threads, i -> orderService.placeOrder(forms.create(i)));
    }

    // Starts `threads` threads, lets them all run `action` at once (any service call), and collects what happened
    private List<Outcome> runTogether(int threads, OrderAction action) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Outcome>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                int threadIndex = i;
                Callable<Outcome> task = () -> {
                    ready.countDown();
                    start.await();                 // everyone waits at the start line
                    try {
                        Order order = action.run(threadIndex);
                        return new Outcome(Outcome.Kind.SUCCESS, order.getOrderNumber(), null);
                    } catch (InsufficientStockException e) {
                        return new Outcome(Outcome.Kind.INSUFFICIENT_STOCK, null, e);
                    } catch (IllegalOrderStatusException e) {
                        return new Outcome(Outcome.Kind.WRONG_STATUS, null, e);
                    } catch (Exception e) {        // e.g. a deadlock or a duplicate order number
                        return new Outcome(Outcome.Kind.OTHER_ERROR, null, e);
                    }
                };
                futures.add(pool.submit(task));
            }
            ready.await();
            start.countDown();                     // go!

            List<Outcome> outcomes = new ArrayList<>();
            for (Future<Outcome> f : futures) {
                outcomes.add(f.get(60, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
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

    private static long count(List<Outcome> outcomes, Outcome.Kind kind) {
        return outcomes.stream().filter(o -> o.kind() == kind).count();
    }

    private static void assertOrderNumbersAreUnique(List<Outcome> outcomes) {
        List<String> numbers = outcomes.stream()
                .filter(o -> o.kind() == Outcome.Kind.SUCCESS)
                .map(Outcome::orderNumber)
                .toList();
        assertThat(numbers).doesNotHaveDuplicates();
    }

    private int stockOf(int productId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM products WHERE id = ?", Integer.class, productId);
    }
}
