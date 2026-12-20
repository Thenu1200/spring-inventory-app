package com.thenu.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.thenu.inventory.entity.OrderItem;
import com.thenu.inventory.entity.Product;

/**
 * Plain unit test: no Spring, no database, so it runs in milliseconds.
 * Each test follows Arrange → Act → Assert.
 */
@DisplayName("TaxCalculator 消費税計算")
class TaxCalculatorTest {

    private final TaxCalculator calculator = new TaxCalculator();

    // ---------- the seed orders (expected values from V2__seed_data.sql) ----------

    @Test
    @DisplayName("受注1: 10%と8%の混在")
    void seedOrder1_mixedRates() {
        List<OrderItem> items = List.of(
                item(120, 10, 50),     // ボールペン（黒） × 50 = 6,000
                item(550, 10, 20),     // コピー用紙 × 20 = 11,000
                item(2400, 8, 5));     // 緑茶 × 5 = 12,000

        TaxResult result = calculator.calculate(items);

        assertThat(result.subtotal()).isEqualTo(29000);
        assertThat(result.taxAmount()).isEqualTo(2660);   // 1,700 + 960
        assertThat(result.total()).isEqualTo(31660);
        assertThat(result.subtotalByRate()).containsExactly(
                entry(8, 12000),
                entry(10, 17000));
        assertThat(result.taxByRate()).containsExactly(
                entry(8, 960),
                entry(10, 1700));
    }

    @Test
    @DisplayName("受注2: 8%の端数187.2円を切り捨てて187円")
    void seedOrder2_roundsDown() {
        List<OrderItem> items = List.of(
                item(300, 10, 10),     // シャープペンシル × 10 = 3,000
                item(980, 10, 5),      // ホッチキス × 5 = 4,900
                item(780, 8, 3));      // インスタントコーヒー × 3 = 2,340

        TaxResult result = calculator.calculate(items);

        assertThat(result.subtotal()).isEqualTo(10240);
        assertThat(result.taxAmount()).isEqualTo(977);    // 790 + 187 (187.2 rounded down)
        assertThat(result.total()).isEqualTo(11217);
    }

    @Test
    @DisplayName("受注5: 10%の明細3行と8%の明細1行")
    void seedOrder5() {
        List<OrderItem> items = List.of(
                item(120, 10, 30),     // ボールペン（赤） × 30 = 3,600
                item(100, 10, 40),     // 消しゴム × 40 = 4,000
                item(420, 10, 6),      // ティッシュペーパー × 6 = 2,520
                item(2400, 8, 2));     // 緑茶 × 2 = 4,800

        TaxResult result = calculator.calculate(items);

        assertThat(result.subtotal()).isEqualTo(14920);
        assertThat(result.taxAmount()).isEqualTo(1396);   // 1,012 + 384
        assertThat(result.total()).isEqualTo(16316);
    }

    // ---------- single tax rate ----------

    @Test
    @DisplayName("10%の商品のみ")
    void onlyStandardRate() {
        TaxResult result = calculator.calculate(List.of(item(1000, 10, 3)));

        assertThat(result.subtotal()).isEqualTo(3000);
        assertThat(result.taxAmount()).isEqualTo(300);
        assertThat(result.taxByRate()).containsOnlyKeys(10);
    }

    @Test
    @DisplayName("8%の商品のみ")
    void onlyReducedRate() {
        TaxResult result = calculator.calculate(List.of(item(780, 8, 3)));

        assertThat(result.subtotal()).isEqualTo(2340);
        assertThat(result.taxAmount()).isEqualTo(187);
        assertThat(result.taxByRate()).containsOnlyKeys(8);
    }

    // ---------- rounding ----------

    @Test
    @DisplayName("端数切り捨て: 99円 × 8% = 7.92円 → 7円")
    void roundsDownSmallFraction() {
        TaxResult result = calculator.calculate(List.of(item(99, 8, 1)));

        assertThat(result.taxAmount()).isEqualTo(7);
    }

    @Test
    @DisplayName("端数処理は明細ごとではなく税率ごとに1回（インボイス制度）")
    void roundsOncePerRateNotPerLine() {
        // Two separate lines of ¥99 at 8%.
        //   per rate (correct):  198 × 8% = 15.84 → 15
        //   per line (wrong):    7 + 7    = 14
        List<OrderItem> items = List.of(item(99, 8, 1), item(99, 8, 1));

        TaxResult result = calculator.calculate(items);

        assertThat(result.taxAmount()).isEqualTo(15);
    }

    // ---------- edge cases ----------

    @Test
    @DisplayName("明細なし: すべて0円")
    void emptyOrder() {
        TaxResult result = calculator.calculate(List.of());

        assertThat(result.subtotal()).isZero();
        assertThat(result.taxAmount()).isZero();
        assertThat(result.total()).isZero();
        assertThat(result.subtotalByRate()).isEmpty();
    }

    @Test
    @DisplayName("高額: 計算途中でintを超えても正しく計算できる")
    void largeAmountDoesNotOverflowMidCalculation() {
        // 300,000,000 × 10 = 3,000,000,000, which is more than int can hold (2,147,483,647).
        // The final tax (30,000,000) fits, so the result must still be correct.
        TaxResult result = calculator.calculate(List.of(item(300_000_000, 10, 1)));

        assertThat(result.taxAmount()).isEqualTo(30_000_000);
        assertThat(result.total()).isEqualTo(330_000_000);
    }

    @Test
    @DisplayName("INT列に入らない金額はエラーにする（黙って誤った値にしない）")
    void tooLargeAmountFailsInsteadOfWrappingAround() {
        // ¥1,000,000,000 × 3 = ¥3,000,000,000: too big for the INT columns
        List<OrderItem> items = List.of(item(1_000_000_000, 10, 3));

        assertThatThrownBy(() -> calculator.calculate(items))
                .isInstanceOf(ArithmeticException.class);
    }

    // ---------- helper ----------

    // Builds an OrderItem the same way the app does: the price and tax rate are copied from a product
    private OrderItem item(int unitPrice, int taxRate, int quantity) {
        Product product = new Product();
        product.setUnitPrice(unitPrice);
        product.setTaxRate(taxRate);
        return new OrderItem(product, quantity);
    }
}
