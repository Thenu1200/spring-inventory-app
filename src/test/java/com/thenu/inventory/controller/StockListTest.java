package com.thenu.inventory.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.thenu.inventory.entity.Product;
import com.thenu.inventory.service.StockSummary;

import jakarta.persistence.EntityManagerFactory;

/**
 * 在庫一覧 (GET /stock): request → controller → service → MySQL → HTML.
 *
 * Three test products sit exactly on the boundaries (境界値), so the tests don't depend on
 * whatever stock the real products happen to have today:
 *   TST-9001  stock 6, reorder 5  → 適正     kana テストア (first by kana)
 *   TST-9002  stock 5, reorder 5  → 要発注   kana テストイ
 *   TST-9003  stock 0, reorder 5  → 在庫切れ kana テストウ (last by kana)
 * By kana they'd be 9001, 9002, 9003; by urgency the list must show 9003, 9002, 9001.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@DisplayName("StockController 在庫一覧")
class StockListTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MockMvc mockMvc;
    private Statistics statistics;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        deleteTestProducts();
        insertTestProduct("TST-9001", "テスト適正", "テストア", 6, 5);
        insertTestProduct("TST-9002", "テスト要発注", "テストイ", 5, 5);
        insertTestProduct("TST-9003", "テスト在庫切れ", "テストウ", 0, 5);
    }

    @AfterEach
    void tearDown() {
        deleteTestProducts();
    }

    // ---------- order and filters ----------

    @Test
    @DisplayName("並び順: 在庫切れ → 要発注 → 適正（フリガナ順より優先）")
    void mostUrgentFirst() throws Exception {
        assertThat(skus(products(get("/stock").param("keyword", "tst-9"))))   // lower case: SKU search ignores case
                .containsExactly("TST-9003", "TST-9002", "TST-9001");
    }

    @Test
    @DisplayName("要発注のみ: 発注点ちょうどの商品は含み、1つ上の商品は含まない")
    void lowOnly_includesTheReorderPointItself() throws Exception {
        assertThat(skus(products(get("/stock").param("keyword", "TST-9").param("lowOnly", "true"))))
                .containsExactly("TST-9003", "TST-9002");
    }

    @Test
    @DisplayName("Javaの判定（Product.getStockLevel）とSQLの絞り込み・並び順が一致する（全商品）")
    void javaRuleAndSqlRuleAgree() throws Exception {
        List<Product> all = products(get("/stock")).getContent();
        List<Product> lowOnly = products(get("/stock").param("lowOnly", "true")).getContent();

        assertThat(all).hasSizeLessThan(20);      // everything on one page, or this test would need paging
        assertThat(skus(lowOnly)).containsExactlyInAnyOrderElementsOf(
                all.stream().filter(p -> p.getStockLevel().needsReorder()).map(Product::getSku).toList());
        assertThat(all).isSortedAccordingTo(Comparator.comparing(Product::getStockLevel));   // OUT, LOW, OK
    }

    @Test
    @DisplayName("件数: 在庫切れ・要発注の件数がJavaの判定と一致し、無効な商品は数えない")
    void summaryMatchesTheList() throws Exception {
        MvcResult result = perform(get("/stock"));
        StockSummary summary = (StockSummary) result.getModelAndView().getModel().get("summary");
        @SuppressWarnings("unchecked")
        List<Product> all = ((Page<Product>) result.getModelAndView().getModel().get("products")).getContent();

        assertThat(summary.outOfStock()).isEqualTo(all.stream().filter(p -> p.getStockLevel().name().equals("OUT")).count());
        assertThat(summary.low()).isEqualTo(all.stream().filter(p -> p.getStockLevel().name().equals("LOW")).count());
        assertThat(summary.outOfStock()).isGreaterThanOrEqualTo(1);    // at least TST-9003
    }

    @Test
    @DisplayName("無効な商品（廃番）は表示しない")
    void inactiveProductsAreHidden() throws Exception {
        String html = html(get("/stock"));
        assertThat(html).contains("TST-9003").doesNotContain("DLY-0003");    // ゴミ袋: inactive in the seed data
    }

    @Test
    @DisplayName("検索: カテゴリ・半角カナのキーワードで絞り込める")
    void filtersByCategoryAndKeyword() throws Exception {
        assertThat(products(get("/stock").param("categoryId", "2")).getContent())
                .isNotEmpty()
                .allSatisfy(p -> assertThat(p.getSku()).startsWith("OFC-"));

        assertThat(skus(products(get("/stock").param("keyword", "ﾃｽﾄｲ"))))  // half-width kana → テストイ
                .containsExactly("TST-9002");
    }

    @Test
    @DisplayName("ページングのリンクは検索条件を引き継ぐ")
    void pageLinksKeepFilters() throws Exception {
        MvcResult result = perform(get("/stock").param("categoryId", "1").param("lowOnly", "true"));
        assertThat(result.getModelAndView().getModel().get("pageLinkBase"))
                .isEqualTo("/stock?categoryId=1&lowOnly=true&page=");
    }

    @Test
    @DisplayName("SQLの数は商品数に関係なく一定（カテゴリ名でN+1が起きない）")
    void fixedNumberOfStatements() throws Exception {
        statistics.clear();
        String html = html(get("/stock"));
        long statements = statistics.getPrepareStatementCount();

        assertThat(html).contains("文房具").contains("食品・飲料");    // category names were shown...
        // ...with at most: the page (+ count when there are more pages), the summary, the categories
        assertThat(statements).isLessThanOrEqualTo(4);
    }

    // ---------- helpers ----------

    private MvcResult perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request).andExpect(status().isOk()).andReturn();
    }

    @SuppressWarnings("unchecked")
    private Page<Product> products(MockHttpServletRequestBuilder request) throws Exception {
        return (Page<Product>) perform(request).getModelAndView().getModel().get("products");
    }

    private String html(MockHttpServletRequestBuilder request) throws Exception {
        return perform(request).getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static List<String> skus(Page<Product> page) {
        return skus(page.getContent());
    }

    private static List<String> skus(List<Product> products) {
        return products.stream().map(Product::getSku).toList();
    }

    private void insertTestProduct(String sku, String name, String kana, int stock, int reorderLevel) {
        jdbc.update("""
                INSERT INTO products (sku, name, name_kana, category_id, unit_price, tax_rate,
                                      stock_quantity, reorder_level, is_active)
                VALUES (?, ?, ?, 1, 100, 10, ?, ?, TRUE)
                """, sku, name, kana, stock, reorderLevel);
    }

    private void deleteTestProducts() {
        jdbc.update("DELETE FROM products WHERE sku LIKE 'TST-9%'");
    }
}
