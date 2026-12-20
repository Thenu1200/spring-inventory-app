package com.thenu.inventory.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * 受注登録画面 (order entry screen): request → controller → service → MySQL → HTML.
 * Not @Transactional, like OrderServiceTest: placeOrder must commit or roll back for real.
 */
@SpringBootTest
@DisplayName("OrderController 受注登録画面")
class OrderControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mockMvc;
    private DatabaseSnapshot snapshot;

    // Stock at the start of each test (not the seed values, so orders placed in the app don't break the tests)
    private int penBefore;
    private int teaBefore;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        snapshot = DatabaseSnapshot.take(jdbc);
        penBefore = stockOf(1);
        teaBefore = stockOf(10);
    }

    @AfterEach
    void tearDown() {
        snapshot.restore();
    }

    @Test
    @DisplayName("表示: 空の行が5行あり、無効な顧客・商品は選べない")
    void showsEmptyFormWithActiveChoicesOnly() throws Exception {
        String html = html(mockMvc.perform(get("/orders/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("orders/form"))
                .andReturn());

        assertThat(html).contains("name=\"lines[4].productId\"").doesNotContain("name=\"lines[5].productId\"");
        assertThat(html).contains("<optgroup label=\"文房具\">");
        assertThat(html).contains("緑茶 500ml 24本入 ※（在庫" + teaBefore + "）");   // 8% item is marked
        assertThat(html).doesNotContain("value=\"15\"");                  // inactive product
        assertThat(html).doesNotContain("C-00005");                      // inactive customer
    }

    @Test
    @DisplayName("登録成功: リダイレクトして受注番号を表示、在庫が減る")
    void placesOrderAndRedirects() throws Exception {
        mockMvc.perform(order(2)
                        .param("lines[0].productId", "1").param("lines[0].quantity", "10")
                        .param("lines[1].productId", "").param("lines[1].quantity", "")   // blank row
                        .param("lines[7].productId", "10").param("lines[7].quantity", "1") // row added by JavaScript
                        .param("requestedDeliveryDate", LocalDate.now().plusDays(3).toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/orders/*"))
                .andExpect(flash().attribute("message", startsWith("受注を登録しました（受注番号：ORD-")));

        assertThat(stockOf(1)).isEqualTo(penBefore - 10);
        assertThat(stockOf(10)).isEqualTo(teaBefore - 1);
    }

    @Test
    @DisplayName("在庫不足: 画面に戻り、エラーと入力した行がそのまま表示され、何も保存されない")
    void insufficientStock_showsErrorAndKeepsRows() throws Exception {
        int ordersBefore = jdbc.queryForObject("SELECT COUNT(*) FROM orders", Integer.class);
        String tooMany = String.valueOf(teaBefore + 2);

        String html = html(mockMvc.perform(order(2)
                        .param("lines[0].productId", "1").param("lines[0].quantity", "10")
                        .param("lines[1].productId", "10").param("lines[1].quantity", tooMany))
                .andExpect(status().isOk())
                .andExpect(view().name("orders/form"))
                .andExpect(model().attributeHasErrors("orderForm"))
                .andReturn());

        assertThat(html).contains("在庫が不足しています。在庫数：" + teaBefore + "、注文数：" + tooMany);
        assertThat(html).contains("name=\"lines[1].quantity\" value=\"" + tooMany + "\"");   // the row as entered
        assertThat(html).containsPattern("value=\"10\"[^>]*selected");          // 緑茶 still selected
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM orders", Integer.class)).isEqualTo(ordersBefore);
        assertThat(stockOf(1)).isEqualTo(penBefore);                           // line 1 rolled back too
    }

    @Test
    @DisplayName("入力チェック: 商品なし・数量なし・重複・過去の納期")
    void validationErrors() throws Exception {
        mockMvc.perform(order(2).param("lines[0].productId", ""))
                .andExpect(model().attributeHasFieldErrors("orderForm", "anyLineFilled"));

        mockMvc.perform(order(2).param("lines[0].productId", "1").param("lines[0].quantity", ""))
                .andExpect(model().attributeHasFieldErrors("orderForm", "lines[0].quantityGivenForProduct"));

        mockMvc.perform(order(2)
                        .param("lines[0].productId", "1").param("lines[0].quantity", "1")
                        .param("lines[1].productId", "1").param("lines[1].quantity", "2"))
                .andExpect(model().attributeHasFieldErrors("orderForm", "noDuplicateProducts"));

        String html = html(mockMvc.perform(order(2)
                        .param("lines[0].productId", "1").param("lines[0].quantity", "0")
                        .param("requestedDeliveryDate", LocalDate.now().minusDays(1).toString()))
                .andExpect(model().attributeHasFieldErrors("orderForm", "lines[0].quantity", "requestedDeliveryDate"))
                .andReturn());
        assertThat(html).contains("数量は1以上で入力してください").contains("希望納期には今日以降の日付を入力してください");

        mockMvc.perform(order(null).param("lines[0].productId", "1").param("lines[0].quantity", "1"))
                .andExpect(model().attributeHasFieldErrors("orderForm", "customerId"));

        assertThat(stockOf(1)).isEqualTo(penBefore);
    }

    // ---------- helpers ----------

    private static MockHttpServletRequestBuilder order(Integer customerId) {
        return post("/orders").param("customerId", customerId == null ? "" : customerId.toString());
    }

    private static String html(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private int stockOf(int productId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM products WHERE id = ?", Integer.class, productId);
    }
}
