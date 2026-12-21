package com.thenu.inventory.form;

import java.text.Normalizer;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 入荷登録フォーム (receiving stock for ONE product). The product comes from the URL
 * (/stock/{productId}/receive), so it isn't a form field and can't be tampered with here.
 */
public class ReceiveForm {

    // Same limits as an order line (OrderLineForm)
    @NotNull(message = "{stock.receive.quantity.required}")
    @Min(value = 1, message = "{stock.receive.quantity.min}")
    @Max(value = 99999, message = "{stock.receive.quantity.max}")
    private Integer quantity;

    // 備考: e.g. 納品書番号 or the supplier. Optional.
    @Size(max = 200, message = "{stock.note.size}")
    private String note;

    // ---------- Getters and Setters ----------

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public String getNote() {
        return note;
    }

    // NFKC (full-width letters and digits → half-width), trimmed; empty → null (NULL in the database)
    public void setNote(String note) {
        String v = (note == null) ? "" : Normalizer.normalize(note, Normalizer.Form.NFKC).trim();
        this.note = v.isEmpty() ? null : v;
    }
}
