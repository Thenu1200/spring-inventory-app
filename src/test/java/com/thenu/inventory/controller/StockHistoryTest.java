package com.thenu.inventory.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.thenu.inventory.repository.MovementHistoryRow;
import com.thenu.inventory.service.StockService;

import jakarta.persistence.EntityManagerFactory;

/**
 * 入出庫履歴 (GET /stock/{id}/movements).
 *
 * A test product TST-9101 gets five known movements, so every 残高 is known exactly:
 *
 *   #  日時                 区分      数量   残高
 *   1  2026-12-01 09:00:00  入荷      +50    50
 *   2  2026-12-02 10:00:00  受注      -10    40   (order 1: ORD-20261201-0001)
 *   3  2026-12-03 11:00:00  棚卸調整   +5    45   入荷漏れ
 *   4  2026-12-04 12:00:00  入荷       +7    52   ┐ the SAME second:
 *   5  2026-12-04 12:00:00  棚卸調整   -2    50   ┘ the id decides the order
 *
 * The screen shows them newest first: 5, 4, 3, 2, 1.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@DisplayName("StockController 入出庫履歴")
class StockHistoryTest {

    private static final LocalDateTime DAY1 = LocalDateTime.of(2026, 12, 1, 9, 0);

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private StockService stockService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MockMvc mockMvc;
    private int productId;
    private int[] ids = new int[6];      // ids[1]..ids[5]: the five movements

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        cleanUp();
        jdbc.update("""
                INSERT INTO products (sku, name, name_kana, category_id, unit_price, tax_rate,
                                      stock_quantity, reorder_level, is_active)
                VALUES ('TST-9101', 'テスト履歴商品', 'テストリレキ', 1, 100, 10, 50, 10, TRUE)
                """);
        productId = jdbc.queryForObject("SELECT id FROM products WHERE sku = 'TST-9101'", Integer.class);

        ids[1] = movement(+50, "PURCHASE", null, "納品書 D-1", DAY1);
        ids[2] = movement(-10, "ORDER", 1, null, DAY1.plusDays(1).plusHours(1));
        ids[3] = movement(+5, "ADJUST", null, "入荷漏れ", DAY1.plusDays(2).plusHours(2));
        ids[4] = movement(+7, "PURCHASE", null, null, DAY1.plusDays(3).plusHours(3));
        ids[5] = movement(-2, "ADJUST", null, "破損", DAY1.plusDays(3).plusHours(3));   // same second as #4
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    // ---------- 残高 ----------

    @Test
    @DisplayName("残高: 新しい順に表示され、各行の残高はその時点の在庫（同じ秒の2件も区別される）")
    void balances() throws Exception {
        List<MovementHistoryRow> rows = rows(get("/stock/{id}/movements", productId));

        assertThat(rows).extracting(MovementHistoryRow::getId)
                .containsExactly(ids[5], ids[4], ids[3], ids[2], ids[1]);
        assertThat(rows).extracting(MovementHistoryRow::getChangeQty).containsExactly(-2, 7, 5, -10, 50);
        assertThat(rows).extracting(MovementHistoryRow::getBalance).containsExactly(50L, 52L, 45L, 40L, 50L);
        assertThat(rows.get(0).getBalance()).isEqualTo(stockOf(productId));        // newest 残高 = current stock
    }

    @Test
    @DisplayName("区分で絞り込んでも残高は変わらない（全件で計算してから絞り込む）")
    void filterDoesNotChangeBalances() throws Exception {
        List<MovementHistoryRow> adjustments = rows(get("/stock/{id}/movements", productId).param("reason", "ADJUST"));

        assertThat(adjustments).extracting(MovementHistoryRow::getId).containsExactly(ids[5], ids[3]);
        assertThat(adjustments).extracting(MovementHistoryRow::getBalance).containsExactly(50L, 45L);  // not -2, 3
    }

    @Test
    @DisplayName("ページング: 2ページ目も残高が正しく続き、リンクは区分を引き継ぐ")
    void pagingKeepsBalancesAndFilter() throws Exception {
        for (int i = 1; i <= 25; i++) {                       // 25 more receipts of +1, one per second
            movement(+1, "PURCHASE", null, null, DAY1.plusDays(10).plusSeconds(i));
        }
        jdbc.update("UPDATE products SET stock_quantity = 75 WHERE id = ?", productId);

        Page<MovementHistoryRow> page0 = page(get("/stock/{id}/movements", productId));
        Page<MovementHistoryRow> page1 = page(get("/stock/{id}/movements", productId).param("page", "1"));

        assertThat(page0.getTotalElements()).isEqualTo(30);
        assertThat(page0.getContent()).hasSize(20);
        assertThat(page1.getContent()).hasSize(10);
        assertThat(page0.getContent().get(0).getBalance()).isEqualTo(75L);
        assertThat(page1.getContent()).extracting(MovementHistoryRow::getBalance)
                .containsExactly(55L, 54L, 53L, 52L, 51L, 50L, 52L, 45L, 40L, 50L);   // the rest, continued
        assertEveryBalanceFollowsTheOneBefore(page0.getContent(), page1.getContent());

        MvcResult filtered = perform(get("/stock/{id}/movements", productId).param("reason", "PURCHASE"));
        assertThat(filtered.getModelAndView().getModel().get("pageLinkBase"))
                .isEqualTo("/stock/" + productId + "/movements?reason=PURCHASE&page=");
    }

    @Test
    @DisplayName("実データ: すべての商品で、最新の残高が現在の在庫と一致する")
    void realProducts_newestBalanceIsCurrentStock() {
        List<Map<String, Object>> products = jdbc.queryForList("SELECT id, stock_quantity FROM products");
        for (Map<String, Object> p : products) {
            int id = ((Number) p.get("id")).intValue();
            List<MovementHistoryRow> newest = stockService.history(id, null, PageRequest.of(0, 1)).getContent();
            long expected = ((Number) p.get("stock_quantity")).longValue();
            long actual = newest.isEmpty() ? 0 : newest.get(0).getBalance();
            assertThat(actual).as("product %d", id).isEqualTo(expected);
        }
    }

    // ---------- screen ----------

    @Test
    @DisplayName("画面: 区分・符号つき数量・受注番号リンク・備考を表示し、在庫一覧に履歴ボタンがある")
    void screen() throws Exception {
        String html = html(get("/stock/{id}/movements", productId));

        assertThat(html).contains("テスト履歴商品")
                        .contains(">棚卸調整</span>").contains(">受注</span>").contains(">入荷</span>")
                        .contains(">+7</td>").contains(">-10</td>")
                        .contains("href=\"/orders/1\"").contains("ORD-20261201-0001")
                        .contains("入荷漏れ").contains("納品書 D-1")
                        .contains("2026/12/04 12:00");

        assertThat(html(get("/stock"))).contains("href=\"/stock/" + productId + "/movements\"");
    }

    @Test
    @DisplayName("SQLは最大3回（商品・履歴・件数）。受注番号はJOINで取得（N+1なし）")
    void fixedNumberOfStatements() throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        html(get("/stock/{id}/movements", productId));

        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(3);
    }

    @Test
    @DisplayName("存在しない商品は404")
    void unknownProduct404() throws Exception {
        mockMvc.perform(get("/stock/{id}/movements", 999_999)).andExpect(status().isNotFound());
    }

    // ---------- helpers ----------

    // Newest first: each row's 残高 = the next (older) row's 残高 + this row's 数量
    private static void assertEveryBalanceFollowsTheOneBefore(List<MovementHistoryRow> page0, List<MovementHistoryRow> page1) {
        List<MovementHistoryRow> all = new java.util.ArrayList<>(page0);
        all.addAll(page1);
        for (int i = 0; i < all.size() - 1; i++) {
            assertThat(all.get(i).getBalance())
                    .as("row %d", i)
                    .isEqualTo(all.get(i + 1).getBalance() + all.get(i).getChangeQty());
        }
        MovementHistoryRow oldest = all.get(all.size() - 1);
        assertThat(oldest.getBalance()).isEqualTo(oldest.getChangeQty().longValue());
    }

    private int movement(int change, String reason, Integer orderId, String note, LocalDateTime at) {
        jdbc.update("""
                INSERT INTO stock_movements (product_id, change_qty, reason, order_id, note, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, productId, change, reason, orderId, note, at);
        return jdbc.queryForObject("SELECT MAX(id) FROM stock_movements WHERE product_id = ?", Integer.class, productId);
    }

    private void cleanUp() {
        jdbc.update("DELETE m FROM stock_movements m JOIN products p ON p.id = m.product_id WHERE p.sku = 'TST-9101'");
        jdbc.update("DELETE FROM products WHERE sku = 'TST-9101'");
    }

    private MvcResult perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request).andExpect(status().isOk()).andReturn();
    }

    @SuppressWarnings("unchecked")
    private Page<MovementHistoryRow> page(MockHttpServletRequestBuilder request) throws Exception {
        return (Page<MovementHistoryRow>) perform(request).getModelAndView().getModel().get("movements");
    }

    private List<MovementHistoryRow> rows(MockHttpServletRequestBuilder request) throws Exception {
        return page(request).getContent();
    }

    private String html(MockHttpServletRequestBuilder request) throws Exception {
        return perform(request).getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private int stockOf(int id) {
        return jdbc.queryForObject("SELECT stock_quantity FROM products WHERE id = ?", Integer.class, id);
    }
}
