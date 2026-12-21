package com.thenu.inventory.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Product.adjustStockTo (棚卸調整). A plain unit test: no Spring, no database.
 */
@DisplayName("Product 棚卸調整")
class ProductAdjustStockTest {

    @Test
    @DisplayName("実棚数が少ない: 在庫を実棚数にし、差異はマイナス")
    void fewerThanBooked() {
        Product p = productWithStock(20);
        assertThat(p.adjustStockTo(18)).isEqualTo(-2);
        assertThat(p.getStockQuantity()).isEqualTo(18);
    }

    @Test
    @DisplayName("実棚数が多い: 差異はプラス")
    void moreThanBooked() {
        Product p = productWithStock(20);
        assertThat(p.adjustStockTo(25)).isEqualTo(5);
        assertThat(p.getStockQuantity()).isEqualTo(25);
    }

    @Test
    @DisplayName("一致: 差異0、在庫はそのまま")
    void sameAsBooked() {
        Product p = productWithStock(20);
        assertThat(p.adjustStockTo(20)).isZero();
        assertThat(p.getStockQuantity()).isEqualTo(20);
    }

    @Test
    @DisplayName("実棚数0は有効（すべて無くなっていた）")
    void countedZero() {
        Product p = productWithStock(3);
        assertThat(p.adjustStockTo(0)).isEqualTo(-3);
        assertThat(p.getStockQuantity()).isZero();
    }

    @Test
    @DisplayName("マイナスの実棚数はエラー、在庫は変わらない")
    void negativeCountIsRefused() {
        Product p = productWithStock(20);
        assertThatThrownBy(() -> p.adjustStockTo(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(p.getStockQuantity()).isEqualTo(20);
    }

    private static Product productWithStock(int stock) {
        Product p = new Product();
        p.increaseStock(stock);
        return p;
    }
}
