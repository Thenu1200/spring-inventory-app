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

import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.form.ReceiveForm;
import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * 入荷と受注の同時実行 (receipts and orders at the same moment) against the real MySQL database.
 * Proves there is no lost update (更新の消失): every receipt and every order is counted.
 * Not @Transactional; DatabaseSnapshot cleans up.
 */
@SpringBootTest
@DisplayName("入荷 同時実行")
class StockConcurrencyTest {

    private static final int CUSTOMER_TEST_KOGYO = 2;
    private static final int PEN_BLACK = 1;      // plenty of stock

    @Autowired
    private StockService stockService;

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
    @DisplayName("同じ商品に入荷10件（+5）と受注10件（-1）を同時に: 在庫は正確に +50 -10（更新の消失なし）")
    void receiptsAndOrdersTogether_noLostUpdate() throws Exception {
        int before = stockOf(PEN_BLACK);

        List<Throwable> errors = runTogether(20, i -> {
            if (i % 2 == 0) {
                stockService.receive(PEN_BLACK, receive(5));
            } else {
                orderService.placeOrder(order(PEN_BLACK, 1));
            }
        });

        assertThat(errors).isEmpty();
        assertThat(stockOf(PEN_BLACK)).isEqualTo(before + 50 - 10);
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();
    }

    // ---------- running threads ----------

    private interface Action {
        void run(int threadIndex);
    }

    // Starts `threads` threads, releases them at the same moment, and returns the exceptions thrown (if any)
    private List<Throwable> runTogether(int threads, Action action) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Throwable>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                int threadIndex = i;
                Callable<Throwable> task = () -> {
                    ready.countDown();
                    start.await();
                    try {
                        action.run(threadIndex);
                        return null;
                    } catch (Exception e) {
                        return e;
                    }
                };
                futures.add(pool.submit(task));
            }
            ready.await();
            start.countDown();

            List<Throwable> errors = new ArrayList<>();
            for (Future<Throwable> f : futures) {
                Throwable t = f.get(60, TimeUnit.SECONDS);
                if (t != null) {
                    errors.add(t);
                }
            }
            return errors;
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------- helpers ----------

    private static ReceiveForm receive(int quantity) {
        ReceiveForm form = new ReceiveForm();
        form.setQuantity(quantity);
        return form;
    }

    private static OrderForm order(int productId, int quantity) {
        OrderForm form = new OrderForm();
        form.setCustomerId(CUSTOMER_TEST_KOGYO);
        form.setLines(new ArrayList<>(List.of(new OrderLineForm(productId, quantity))));
        return form;
    }

    private int stockOf(int productId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM products WHERE id = ?", Integer.class, productId);
    }
}
