package com.thenu.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.nio.charset.StandardCharsets;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.thenu.inventory.exception.StockChangedException;
import com.thenu.inventory.form.AdjustForm;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * 棚卸調整: StockService.adjust() and the 入力 → 確認 → 完了 screens
 * against the real MySQL database. Not @Transactional; DatabaseSnapshot cleans up.
 */
@SpringBootTest
@DisplayName("棚卸調整")
class StockAdjustTest {

    private static final int ERASER = 4;     // 消しゴム STA-0004

    @Autowired
    private StockService stockService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mockMvc;
    private DatabaseSnapshot snapshot;
    private int book;          // 帳簿在庫 of 消しゴム at the start of the test

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        snapshot = DatabaseSnapshot.take(jdbc);
        book = stockOf(ERASER);
    }

    @AfterEach
    void tearDown() {
        snapshot.restore();
    }

    // ---------- service ----------

    @Test
    @DisplayName("減少: 在庫が実棚数になり、マイナスのADJUST履歴に理由が残る")
    void adjustDown_recordsNegativeMovementWithReason() {
        StockChange change = stockService.adjust(ERASER, form(book - 2, book, "破損"));

        assertThat(change.change()).isEqualTo(-2);
        assertThat(stockOf(ERASER)).isEqualTo(book - 2);
        assertThat(lastMovement()).containsEntry("change_qty", -2)
                                  .containsEntry("reason", "ADJUST")
                                  .containsEntry("note", "破損");
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();
    }

    @Test
    @DisplayName("増加: プラスのADJUST履歴")
    void adjustUp_recordsPositiveMovement() {
        stockService.adjust(ERASER, form(book + 5, book, "入荷漏れ"));

        assertThat(stockOf(ERASER)).isEqualTo(book + 5);
        assertThat(lastMovement()).containsEntry("change_qty", 5).containsEntry("reason", "ADJUST");
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();
    }

    @Test
    @DisplayName("差異0: 何も保存しない")
    void noDifference_savesNothing() {
        int movementsBefore = movementCount();

        StockChange change = stockService.adjust(ERASER, form(book, book, "定期棚卸"));

        assertThat(change.change()).isZero();
        assertThat(stockOf(ERASER)).isEqualTo(book);
        assertThat(movementCount()).isEqualTo(movementsBefore);
    }

    @Test
    @DisplayName("画面を開いた後に在庫が変わっていたら（受注が入った等）、調整しない")
    void staleScreen_isRefused() {
        AdjustForm shownBeforeTheOrder = form(book - 1, book, "数え間違い");
        orderService.placeOrder(order(ERASER, 2));             // meanwhile, an order takes 2

        assertThatThrownBy(() -> stockService.adjust(ERASER, shownBeforeTheOrder))
                .isInstanceOfSatisfying(StockChangedException.class, e -> {
                    assertThat(e.getExpected()).isEqualTo(book);
                    assertThat(e.getActual()).isEqualTo(book - 2);
                });
        assertThat(stockOf(ERASER)).isEqualTo(book - 2);                       // only the order changed it
        assertThat(lastMovement()).containsEntry("reason", "ORDER");           // no ADJUST was recorded
    }

    @Test
    @DisplayName("無効（廃番）の商品も調整できる（現物があるため）")
    void inactiveProductCanBeAdjusted() {
        jdbc.update("UPDATE products SET is_active = FALSE WHERE id = ?", ERASER);
        try {
            stockService.adjust(ERASER, form(book + 3, book, "廃番品の入荷"));
            assertThat(stockOf(ERASER)).isEqualTo(book + 3);
        } finally {
            jdbc.update("UPDATE products SET is_active = TRUE WHERE id = ?", ERASER);   // DatabaseSnapshot doesn't restore this
        }
    }

    // ---------- screens: 入力 → 確認 → 完了 ----------

    @Test
    @DisplayName("①入力: 在庫一覧に調整ボタンがあり、入力画面は表示中の在庫をhiddenで持つ")
    void inputScreen() throws Exception {
        assertThat(html(get("/stock"))).contains("href=\"/stock/" + ERASER + "/adjust\"");

        String page = html(get("/stock/{id}/adjust", ERASER));
        assertThat(page).contains("消しゴム").contains("<strong>① 入力</strong>")
                        .contains("name=\"expectedStock\" value=\"" + book + "\"")
                        .contains("<option value=\"破損\">");          // reason suggestions
    }

    @Test
    @DisplayName("②確認: 差異を表示し、まだ何も保存しない")
    void confirmScreen_showsDifferenceAndSavesNothing() throws Exception {
        int movementsBefore = movementCount();

        String page = html(confirm(book - 2, book, "破損"));

        assertThat(page).contains("<strong>② 確認</strong>")
                        .contains("id=\"confirm-difference\">-2<")
                        .contains("name=\"countedQuantity\" value=\"" + (book - 2) + "\"")   // hidden, for 確定
                        .contains("name=\"back\"");
        assertThat(stockOf(ERASER)).isEqualTo(book);
        assertThat(movementCount()).isEqualTo(movementsBefore);
    }

    @Test
    @DisplayName("「修正する」: 入力画面に戻り、入力した値が残っている")
    void backButton_keepsValues() throws Exception {
        String page = mockMvc.perform(post("/stock/{id}/adjust", ERASER)
                        .param("back", "true")
                        .param("countedQuantity", String.valueOf(book - 2))
                        .param("expectedStock", String.valueOf(book))
                        .param("note", "破損"))
                .andExpect(status().isOk())
                .andExpect(view().name("stock/adjust"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(page).contains("value=\"" + (book - 2) + "\"").contains("value=\"破損\"");
        assertThat(stockOf(ERASER)).isEqualTo(book);
    }

    @Test
    @DisplayName("③確定: 保存して在庫一覧へリダイレクトし、差異つきのメッセージを表示")
    void commit_savesAndRedirects() throws Exception {
        mockMvc.perform(commit(book - 2, book, "破損"))
                .andExpect(redirectedUrl("/stock"))
                .andExpect(flash().attribute("message",
                        "消しゴム（STA-0004）の在庫を調整しました（在庫 " + book + " → " + (book - 2) + "、差異 -2）"));

        assertThat(stockOf(ERASER)).isEqualTo(book - 2);
    }

    @Test
    @DisplayName("③確定（差異0）: 何も保存せず、その旨を表示")
    void commit_noDifference() throws Exception {
        mockMvc.perform(commit(book, book, "定期棚卸"))
                .andExpect(redirectedUrl("/stock"))
                .andExpect(flash().attribute("message", "消しゴム（STA-0004）は差異がないため、在庫を変更しませんでした"));
    }

    @Test
    @DisplayName("入力エラー（実棚数なし・マイナス・理由なし）は日本語で表示し、確認画面へ進まない")
    void validationErrors() throws Exception {
        assertThat(html(confirm(null, book, "破損"))).contains("実棚数を入力してください");
        assertThat(html(confirm(-1, book, "破損"))).contains("実棚数は0以上で入力してください");
        assertThat(html(confirm(book, book, "   "))).contains("理由を入力してください");

        // 確定 validates again: the hidden fields on the confirm screen could have been edited
        mockMvc.perform(commit(book - 1, book, ""))
                .andExpect(status().isOk())
                .andExpect(view().name("stock/adjust"))
                .andExpect(model().attributeHasFieldErrors("adjustForm", "note"));
        assertThat(stockOf(ERASER)).isEqualTo(book);
    }

    @Test
    @DisplayName("確認画面を見ている間に受注が入ったら、確定は拒否して現在の在庫で入力し直させる")
    void commitAfterStockChanged_showsInputAgainWithCurrentStock() throws Exception {
        orderService.placeOrder(order(ERASER, 2));

        String page = mockMvc.perform(commit(book - 1, book, "数え間違い"))
                .andExpect(status().isOk())
                .andExpect(view().name("stock/adjust"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(page).contains("在庫数が変更されています（表示時 " + book + " → 現在 " + (book - 2) + "）")
                        .contains("name=\"expectedStock\" value=\"" + (book - 2) + "\"")   // now the current stock
                        .contains("id=\"current-stock\">" + (book - 2) + "<");
        assertThat(stockOf(ERASER)).isEqualTo(book - 2);
    }

    @Test
    @DisplayName("存在しない商品は404")
    void unknownProduct404() throws Exception {
        mockMvc.perform(get("/stock/{id}/adjust", 999_999)).andExpect(status().isNotFound());
    }

    // ---------- helpers ----------

    private MockHttpServletRequestBuilder confirm(Integer counted, int expected, String note) {
        return params(post("/stock/{id}/adjust/confirm", ERASER), counted, expected, note);
    }

    private MockHttpServletRequestBuilder commit(Integer counted, int expected, String note) {
        return params(post("/stock/{id}/adjust", ERASER), counted, expected, note);
    }

    private static MockHttpServletRequestBuilder params(MockHttpServletRequestBuilder b,
                                                        Integer counted, int expected, String note) {
        return b.param("countedQuantity", counted == null ? "" : String.valueOf(counted))
                .param("expectedStock", String.valueOf(expected))
                .param("note", note);
    }

    private String html(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static AdjustForm form(int counted, int expected, String note) {
        AdjustForm form = new AdjustForm();
        form.setCountedQuantity(counted);
        form.setExpectedStock(expected);
        form.setNote(note);
        return form;
    }

    private static OrderForm order(int productId, int quantity) {
        OrderForm form = new OrderForm();
        form.setCustomerId(2);
        form.setLines(new ArrayList<>(List.of(new OrderLineForm(productId, quantity))));
        return form;
    }

    private int stockOf(int productId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM products WHERE id = ?", Integer.class, productId);
    }

    private int movementCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM stock_movements", Integer.class);
    }

    private Map<String, Object> lastMovement() {
        return jdbc.queryForMap(
                "SELECT change_qty, reason, note FROM stock_movements WHERE product_id = ? ORDER BY id DESC LIMIT 1", ERASER);
    }
}
