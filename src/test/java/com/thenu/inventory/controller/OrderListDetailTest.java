package com.thenu.inventory.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.service.OrderService;
import com.thenu.inventory.support.DatabaseSnapshot;

import jakarta.persistence.EntityManagerFactory;

/**
 * 受注一覧・受注詳細. Hibernate statistics are switched on so the test can COUNT the SQL
 * statements a page runs: proof that there is no N+1 problem.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@DisplayName("OrderController 受注一覧・受注詳細")
class OrderListDetailTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private OrderService orderService;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MockMvc mockMvc;
    private DatabaseSnapshot snapshot;
    private Statistics statistics;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        snapshot = DatabaseSnapshot.take(jdbc);
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    }

    @AfterEach
    void tearDown() {
        snapshot.restore();
    }

    // ---------- N+1 ----------

    @Test
    @DisplayName("一覧: 受注が増えてもSQLの数は増えない（N+1問題なし）")
    void listQueryCountDoesNotGrowWithOrders() throws Exception {
        long before = statementsFor(get("/orders"));

        // 10 more orders, for 4 different customers
        for (int i = 0; i < 10; i++) {
            placeOrder(1 + (i % 4));
        }
        long after = statementsFor(get("/orders"));

        // With N+1 this would grow by one query per customer shown; with JOIN FETCH it stays the same
        assertThat(after).isEqualTo(before);
        assertThat(after).isLessThanOrEqualTo(2);   // the page query (+ the count, when there is more than one page)
    }

    @Test
    @DisplayName("詳細: 受注・顧客・明細・商品を1回のSQLで取得する")
    void detailRunsOneQuery() throws Exception {
        assertThat(statementsFor(get("/orders/1"))).isEqualTo(1);
    }

    // ---------- list ----------

    @Test
    @DisplayName("一覧: 新しい順に表示され、詳細へのリンクがある")
    void listShowsNewestFirst() throws Exception {
        String html = html(get("/orders"));

        assertThat(html).contains("href=\"/orders/1\"").contains("株式会社サンプル商事");
        assertThat(html.indexOf("ORD-20261212-0001")).isLessThan(html.indexOf("ORD-20261201-0001"));
        assertThat(html).contains(">キャンセル</span>").contains(">出荷済</span>");
    }

    @Test
    @DisplayName("検索: ステータス・キーワード（全角・小文字も可）で絞り込める")
    void filtersByStatusAndKeyword() throws Exception {
        String cancelled = html(get("/orders").param("status", "CANCELLED"));
        assertThat(cancelled).contains("ORD-20261210-0001").doesNotContain("ORD-20261201-0001");

        String byCompany = html(get("/orders").param("keyword", "ｻﾝﾌﾟﾙ"));    // half-width kana → サンプル
        assertThat(byCompany).contains("ORD-20261201-0001").contains("ORD-20261210-0001")
                             .doesNotContain("ORD-20261203-0001");

        String byNumber = html(get("/orders").param("keyword", "ord-20261203"));
        assertThat(byNumber).contains("ORD-20261203-0001").contains("全1件");
    }

    @Test
    @DisplayName("期間: 終了日の当日分（16:45の受注）も含まれる")
    void dateRangeIncludesTheWholeLastDay() throws Exception {
        String html = html(get("/orders").param("dateFrom", "2026-12-10").param("dateTo", "2026-12-10"));
        assertThat(html).contains("ORD-20261210-0001").contains("全1件");
    }

    @Test
    @DisplayName("ページング: 2ページ目へのリンクが検索条件を保持する")
    void pagingKeepsFilters() throws Exception {
        for (int i = 0; i < 21; i++) {
            placeOrder(2);
        }
        String html = html(get("/orders").param("status", "RECEIVED"));

        assertThat(html).contains("href=\"/orders?status=RECEIVED&amp;page=1\"");
        String page2 = html(get("/orders").param("status", "RECEIVED").param("page", "1"));
        assertThat(page2).contains("ORD-20261208-0001");              // the oldest RECEIVED order is on page 2
    }

    // ---------- detail ----------

    @Test
    @DisplayName("詳細: 明細・税率ごとの内訳・配送先が表示される")
    void detailShowsItemsAndTaxBreakdown() throws Exception {
        String html = html(get("/orders/2"));

        assertThat(html).contains("ORD-20261203-0001").contains("出荷済");
        assertThat(html).contains("10%対象").contains("8%対象（軽減税率）");
        assertThat(html).contains("¥11,217");                         // stored total of seed order 2
        assertThat(html).contains("様");
    }

    @Test
    @DisplayName("詳細: 存在しない受注は404")
    void unknownOrderIs404() throws Exception {
        mockMvc.perform(get("/orders/999999")).andExpect(status().isNotFound());
    }

    // ---------- helpers ----------

    private long statementsFor(MockHttpServletRequestBuilder request) throws Exception {
        statistics.clear();
        mockMvc.perform(request).andExpect(status().isOk());
        return statistics.getPrepareStatementCount();
    }

    private String html(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private void placeOrder(int customerId) {
        OrderForm form = new OrderForm();
        form.setCustomerId(customerId);
        form.setLines(new ArrayList<>(List.of(new OrderLineForm(1, 1))));
        orderService.placeOrder(form);
    }
}
