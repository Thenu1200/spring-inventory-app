package com.thenu.inventory.entity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.thenu.inventory.entity.enums.StockLevel;

/**
 * 在庫状態の判定 (Product.getStockLevel). A plain unit test: no Spring, no database.
 * The interesting cases are the BOUNDARIES (境界値): stock exactly 0, exactly the reorder point, one above.
 */
class StockLevelTest {

    @ParameterizedTest(name = "在庫{0}・発注点{1} → {2}")
    @CsvSource({
            "0,  0,  OUT",     // no stock is always 在庫切れ, even with no reorder point
            "0,  10, OUT",
            "1,  10, LOW",
            "10, 10, LOW",     // AT the reorder point: order now
            "11, 10, OK",      // one above: still fine
            "5,  0,  OK",      // reorder point 0 = "never warn", unless it runs out
    })
    void stockLevel(int stock, int reorderLevel, StockLevel expected) {
        Product product = new Product();          // starts with stock 0
        product.setReorderLevel(reorderLevel);
        if (stock > 0) {
            product.increaseStock(stock);         // there is no setStockQuantity()
        }

        assertThat(product.getStockLevel()).isEqualTo(expected);
        assertThat(product.getStockLevel().needsReorder()).isEqualTo(expected != StockLevel.OK);
    }
}
