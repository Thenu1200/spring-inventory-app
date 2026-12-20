package com.thenu.inventory.form;


import java.text.Normalizer;

import com.thenu.inventory.entity.Product;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class ProductForm {
    @NotBlank(message = "{product.sku.required}")
    @Size(max = 30, message = "{product.sku.size}")
    @Pattern(regexp = "^[A-Z0-9-]*$", message = "{product.sku.pattern}")
    private String sku;

    @NotBlank(message = "{product.name.required}")
    @Size(max = 100, message = "{product.name.size}")
    private String name;

    @NotBlank(message = "{product.nameKana.required}")
    @Size(max = 200, message = "{product.nameKana.size}")
    @Pattern(regexp = "^[ァ-ヶー　 ]*$", message = "{product.nameKana.pattern}")
    private String nameKana;

    @NotNull(message = "{product.category.required}")
    private Integer categoryId;

    @NotNull(message = "{product.unitPrice.required}")
    @Min(value = 0, message = "{product.unitPrice.min}")
    private Integer unitPrice;

    @NotNull(message = "{product.taxRate.required}")
    private Integer taxRate = 10;

    @NotNull(message = "{product.reorderLevel.required}")
    @Min(value = 0, message = "{product.reorderLevel.min}")
    private Integer reorderLevel;

    // Getters and Setters
    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
    this.sku = (sku == null) ? null
        : Normalizer.normalize(sku, Normalizer.Form.NFKC).trim().toUpperCase();
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = (name == null) ? null
            : Normalizer.normalize(name, Normalizer.Form.NFKC).trim();
    }

    public String getNameKana() {
        return nameKana;
    }

    public void setNameKana(String nameKana) {
        this.nameKana = (nameKana == null) ? null
            : Normalizer.normalize(nameKana, Normalizer.Form.NFKC).trim();
    }

    public Integer getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Integer categoryId) {
        this.categoryId = categoryId;
    }

    public Integer getUnitPrice() {
        return unitPrice;
    }

    public void setUnitPrice(Integer unitPrice) {
        this.unitPrice = unitPrice;
    }

    public Integer getTaxRate() {
        return taxRate;
    }

    public void setTaxRate(Integer taxRate) {
        this.taxRate = taxRate;
    }

    public Integer getReorderLevel() {
        return reorderLevel;
    }

    public void setReorderLevel(Integer reorderLevel) {
        this.reorderLevel = reorderLevel;
    }

    @AssertTrue(message = "{product.taxRate.invalid}")
    public boolean isTaxRateValid() {
        return taxRate == null || taxRate == 8 || taxRate == 10;
    }

    public static ProductForm from(Product product) {
        ProductForm form = new ProductForm();
        form.setSku(product.getSku());
        form.setName(product.getName());
        form.setNameKana(product.getNameKana());
        form.setCategoryId(product.getCategory().getId());
        form.setUnitPrice(product.getUnitPrice());
        form.setTaxRate(product.getTaxRate());
        form.setReorderLevel(product.getReorderLevel());
        return form;
    }
}
