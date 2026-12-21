package com.thenu.inventory.form;

import java.text.Normalizer;

/**
 * 在庫一覧の検索条件 (stock list filters). Bound from the URL of a GET form:
 *   /stock?categoryId=1&keyword=ペン&lowOnly=true
 * Every field is optional.
 */
public class StockSearchForm {

    private Integer categoryId;     // "" in the URL → null (all categories)

    private String keyword;         // SKU, product name or フリガナ

    private boolean lowOnly;        // 「要発注のみ」 checkbox; unchecked = not in the URL = false

    public boolean isEmpty() {
        return categoryId == null && keyword == null && !lowOnly;
    }

    // ---------- Getters and Setters ----------

    public Integer getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Integer categoryId) {
        this.categoryId = categoryId;
    }

    public String getKeyword() {
        return keyword;
    }

    // NFKC (ｹｼｺﾞﾑ → ケシゴム, ＳＴＡ → STA), trimmed; empty → null.
    // Upper-casing for SKUs is done in the query, so product names are searched as typed.
    public void setKeyword(String keyword) {
        String v = (keyword == null) ? "" : Normalizer.normalize(keyword, Normalizer.Form.NFKC).trim();
        this.keyword = v.isEmpty() ? null : v;
    }

    public boolean isLowOnly() {
        return lowOnly;
    }

    public void setLowOnly(boolean lowOnly) {
        this.lowOnly = lowOnly;
    }
}
