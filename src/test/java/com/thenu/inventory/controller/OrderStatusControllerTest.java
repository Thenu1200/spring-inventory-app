package com.thenu.inventory.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.service.OrderService;
import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * 受注詳細画面の出荷・キャンセルボタン: POST → service → MySQL → redirect → HTML.
 * Not @Transactional; DatabaseSnapshot cleans up.
 */
@SpringBootTest
@DisplayName("OrderController 出荷・キャンセル")
class OrderStatusControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private OrderService orderService;

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mockMvc;
    private DatabaseSnapshot snapshot;
    private int penBefore;
    private Order order;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        snapshot = DatabaseSnapshot.take(jdbc);
        penBefore = stockOf(1);
        order = orderService.placeOrder(form(2, new OrderLineForm(1, 10)));   // ペン×10
    }

    @AfterEach
    void tearDown() {
        snapshot.restore();
    }

    @Test
    @DisplayName("受付の受注: 出荷ボタンとキャンセルボタンが表示される")
    void receivedOrder_showsBothButtons() throws Exception {
        String html = detailHtml();

        assertThat(html).contains("action=\"/orders/" + order.getId() + "/ship\"")
                        .contains("action=\"/orders/" + order.getId() + "/cancel\"")
                        .contains("出荷する")
                        .contains("受注をキャンセルする");
    }

    @Test
    @DisplayName("出荷: リダイレクトして完了メッセージ、詳細画面のボタンは消える")
    void ship_redirectsWithMessage_andHidesButtons() throws Exception {
        mockMvc.perform(post("/orders/{id}/ship", order.getId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/orders/" + order.getId()))
                .andExpect(flash().attribute("message", "出荷済にしました（受注番号：" + order.getOrderNumber() + "）"));

        String html = detailHtml();
        assertThat(html).contains("出荷済")
                        .doesNotContain("/ship\"")
                        .doesNotContain("/cancel\"");
        assertThat(stockOf(1)).isEqualTo(penBefore - 10);
    }

    @Test
    @DisplayName("キャンセル: 在庫が戻り、詳細画面にキャンセル済みの案内が出る")
    void cancel_returnsStock_andShowsNote() throws Exception {
        mockMvc.perform(post("/orders/{id}/cancel", order.getId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/orders/" + order.getId()))
                .andExpect(flash().attribute("message",
                        "受注をキャンセルし、在庫を戻しました（受注番号：" + order.getOrderNumber() + "）"));

        assertThat(stockOf(1)).isEqualTo(penBefore);
        assertThat(detailHtml()).contains("この受注はキャンセル済みです。在庫は戻されています。")
                                .doesNotContain("/cancel\"");
    }

    @Test
    @DisplayName("古い画面から出荷済の受注をキャンセル: エラーページではなく、理由を表示して詳細へ戻る")
    void cancelShippedOrder_showsErrorMessage() throws Exception {
        orderService.ship(order.getId());          // e.g. a colleague shipped it in another tab

        mockMvc.perform(post("/orders/{id}/cancel", order.getId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/orders/" + order.getId()))
                .andExpect(flash().attribute("error",
                        "受注番号" + order.getOrderNumber() + "は既に「出荷済」のため、この操作はできません"));

        assertThat(stockOf(1)).isEqualTo(penBefore - 10);   // nothing returned
    }

    @Test
    @DisplayName("GETでは出荷・キャンセルできない（405）")
    void get_isNotAllowed() throws Exception {
        mockMvc.perform(get("/orders/{id}/cancel", order.getId()))
                .andExpect(status().isMethodNotAllowed());

        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, order.getId()))
                .isEqualTo("RECEIVED");
    }

    @Test
    @DisplayName("存在しない受注のキャンセルは404")
    void unknownOrder_404() throws Exception {
        mockMvc.perform(post("/orders/{id}/cancel", 999_999))
                .andExpect(status().isNotFound());
    }

    // ---------- helpers ----------

    private String detailHtml() throws Exception {
        return mockMvc.perform(get("/orders/{id}", order.getId()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static OrderForm form(int customerId, OrderLineForm... lines) {
        OrderForm form = new OrderForm();
        form.setCustomerId(customerId);
        form.setLines(new ArrayList<>(List.of(lines)));
        return form;
    }

    private int stockOf(int productId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM products WHERE id = ?", Integer.class, productId);
    }
}
