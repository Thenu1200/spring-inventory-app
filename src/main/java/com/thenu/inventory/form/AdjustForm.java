package com.thenu.inventory.form;

import java.text.Normalizer;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 棚卸調整フォーム (stock-count adjustment for ONE product; the product comes from the URL).
 *
 * It travels through three screens: 入力 → 確認 → 完了. On the confirm screen every field
 * is a hidden input, so the final POST is validated again: hidden fields can be edited too.
 */
public class AdjustForm {

    // 実棚数: what is physically on the shelf. 0 is valid (nothing left).
    @NotNull(message = "{stock.adjust.counted.required}")
    @Min(value = 0, message = "{stock.adjust.counted.min}")
    @Max(value = 9_999_999, message = "{stock.adjust.counted.max}")
    private Integer countedQuantity;

    // The stock the input screen SHOWED (a hidden field). If the real stock differs at save
    // time, someone changed it in between and the count is refused (StockChangedException).
    @NotNull(message = "{stock.adjust.expectedStock.required}")
    private Integer expectedStock;

    // 理由: required, unlike 入荷. An adjustment without a reason is useless in an audit.
    @NotBlank(message = "{stock.adjust.reason.required}")
    @Size(max = 200, message = "{stock.note.size}")
    private String note;

    // 差異 for the confirm screen: counted - shown. (The saved difference is recalculated
    // under the lock, and the stale check guarantees it's the same number.)
    public Integer getDifference() {
        return (countedQuantity == null || expectedStock == null) ? null : countedQuantity - expectedStock;
    }

    // ---------- Getters and Setters ----------

    public Integer getCountedQuantity() {
        return countedQuantity;
    }

    public void setCountedQuantity(Integer countedQuantity) {
        this.countedQuantity = countedQuantity;
    }

    public Integer getExpectedStock() {
        return expectedStock;
    }

    public void setExpectedStock(Integer expectedStock) {
        this.expectedStock = expectedStock;
    }

    public String getNote() {
        return note;
    }

    // NFKC + trim; empty → null, which @NotBlank then reports as missing
    public void setNote(String note) {
        String v = (note == null) ? "" : Normalizer.normalize(note, Normalizer.Form.NFKC).trim();
        this.note = v.isEmpty() ? null : v;
    }
}
