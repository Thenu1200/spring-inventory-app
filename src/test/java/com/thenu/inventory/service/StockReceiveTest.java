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
import java.util.Map;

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

import com.thenu.inventory.exception.InactiveProductException;
import com.thenu.inventory.exception.ProductNotFoundException;
import com.thenu.inventory.form.ReceiveForm;
import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * 入荷登録: StockService.receive() and the screen (GET/POST /stock/{id}/receive)
 * against the real MySQL database. Not @Transactional; DatabaseSnapshot cleans up.
 */
@SpringBootTest
@DisplayName("入荷登録")
class StockReceiveTest {

    private static final int ERASER = 4;     // 消しゴム STA-0004

    @Autowired
    private StockService stockService;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mockMvc;
    private DatabaseSnapshot snapshot;
    private int eraserBefore;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        snapshot = DatabaseSnapshot.take(jdbc);
        eraserBefore = stockOf(ERASER);
    }

    @AfterEach
    void tearDown() {
        snapshot.restore();
    }

    // ---------- service ----------

    @Test
    @DisplayName("入荷: 在庫が増え、備考つきのPURCHASE履歴が残る")
    void receive_increasesStockAndRecordsMovement() {
        StockChange change = stockService.receive(ERASER, form(30, "  納品書 Ｄ－１２３  "));

        assertThat(change.before()).isEqualTo(eraserBefore);
        assertThat(change.after()).isEqualTo(eraserBefore + 30);
        assertThat(change.sku()).isEqualTo("STA-0004");
        assertThat(stockOf(ERASER)).isEqualTo(eraserBefore + 30);

        Map<String, Object> movement = jdbc.queryForMap(
                "SELECT * FROM stock_movements WHERE product_id = ? ORDER BY id DESC LIMIT 1", ERASER);
        assertThat(movement).containsEntry("change_qty", 30)
                            .containsEntry("reason", "PURCHASE")
                            .containsEntry("note", "納品書 D-123")    // NFKC + trim
                            .containsEntry("order_id", null);
        assertThat(DatabaseSnapshot.productsWhereStockDoesNotMatchHistory(jdbc)).isEmpty();
    }

    @Test
    @DisplayName("入荷: 備考が空ならNULLで保存する")
    void receive_blankNoteIsNull() {
        stockService.receive(ERASER, form(1, "   "));

        assertThat(jdbc.queryForObject(
                "SELECT note FROM stock_movements WHERE product_id = ? ORDER BY id DESC LIMIT 1", String.class, ERASER))
                .isNull();
    }

    @Test
    @DisplayName("無効（廃番）の商品は入荷できず、在庫も履歴も変わらない")
    void receive_inactiveProductIsRefused() {
        jdbc.update("UPDATE products SET is_active = FALSE WHERE id = ?", ERASER);
        try {
            int movementsBefore = movementCount();
            assertThatThrownBy(() -> stockService.receive(ERASER, form(10, null)))
                    .isInstanceOf(InactiveProductException.class);
            assertThat(stockOf(ERASER)).isEqualTo(eraserBefore);
            assertThat(movementCount()).isEqualTo(movementsBefore);
        } finally {
            jdbc.update("UPDATE products SET is_active = TRUE WHERE id = ?", ERASER);   // DatabaseSnapshot doesn't restore this
        }
    }

    @Test
    @DisplayName("存在しない商品はProductNotFoundException")
    void receive_unknownProduct() {
        assertThatThrownBy(() -> stockService.receive(999_999, form(1, null)))
                .isInstanceOf(ProductNotFoundException.class);
    }

    // ---------- screen ----------

    @Test
    @DisplayName("画面: 在庫一覧に入荷ボタンがあり、入荷画面に現在庫が表示される")
    void screen_showsProductAndCurrentStock() throws Exception {
        String list = mockMvc.perform(get("/stock")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(list).contains("href=\"/stock/" + ERASER + "/receive\"");

        String page = mockMvc.perform(get("/stock/{id}/receive", ERASER))
                .andExpect(status().isOk())
                .andExpect(view().name("stock/receive"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(page).contains("消しゴム").contains("STA-0004")
                        .contains("id=\"current-stock\">" + eraserBefore + "<");
    }

    @Test
    @DisplayName("画面: 登録するとリダイレクトし、在庫の変化をメッセージで表示する")
    void screen_receiveRedirectsWithMessage() throws Exception {
        mockMvc.perform(post("/stock/{id}/receive", ERASER).param("quantity", "30").param("note", "D-123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/stock"))
                .andExpect(flash().attribute("message",
                        "消しゴム（STA-0004）を30個入荷しました（在庫 " + eraserBefore + " → " + (eraserBefore + 30) + "）"));

        assertThat(stockOf(ERASER)).isEqualTo(eraserBefore + 30);
    }

    @Test
    @DisplayName("画面: 入荷数の入力エラー（空・0・上限超え・数字以外）は日本語で表示し、在庫は変わらない")
    void screen_validationErrors() throws Exception {
        Map<String, String> cases = Map.of(
                "", "入荷数を入力してください",
                "0", "入荷数は1以上で入力してください",
                "100000", "入荷数は99999以下で入力してください",
                "abc", "数値を入力してください");

        for (Map.Entry<String, String> c : cases.entrySet()) {
            String page = mockMvc.perform(post("/stock/{id}/receive", ERASER).param("quantity", c.getKey()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("stock/receive"))
                    .andExpect(model().attributeHasFieldErrors("receiveForm", "quantity"))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(page).as("quantity '%s'", c.getKey()).contains(c.getValue()).contains("消しゴム");
        }
        assertThat(stockOf(ERASER)).isEqualTo(eraserBefore);
    }

    @Test
    @DisplayName("画面: 無効な商品の入荷はエラーメッセージで在庫一覧へ戻る（GET・POSTとも）")
    void screen_inactiveProductRedirectsWithError() throws Exception {
        jdbc.update("UPDATE products SET is_active = FALSE WHERE id = ?", ERASER);
        try {
            String expected = "消しゴム（STA-0004）は無効のため入荷できません";
            mockMvc.perform(get("/stock/{id}/receive", ERASER))
                    .andExpect(redirectedUrl("/stock"))
                    .andExpect(flash().attribute("error", expected));
            mockMvc.perform(post("/stock/{id}/receive", ERASER).param("quantity", "5"))
                    .andExpect(redirectedUrl("/stock"))
                    .andExpect(flash().attribute("error", expected));
            assertThat(stockOf(ERASER)).isEqualTo(eraserBefore);
        } finally {
            jdbc.update("UPDATE products SET is_active = TRUE WHERE id = ?", ERASER);
        }
    }

    @Test
    @DisplayName("画面: 存在しない商品は404")
    void screen_unknownProduct404() throws Exception {
        mockMvc.perform(get("/stock/{id}/receive", 999_999)).andExpect(status().isNotFound());
    }

    // ---------- helpers ----------

    private static ReceiveForm form(int quantity, String note) {
        ReceiveForm form = new ReceiveForm();
        form.setQuantity(quantity);
        form.setNote(note);
        return form;
    }

    private int stockOf(int productId) {
        return jdbc.queryForObject("SELECT stock_quantity FROM products WHERE id = ?", Integer.class, productId);
    }

    private int movementCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM stock_movements", Integer.class);
    }
}
