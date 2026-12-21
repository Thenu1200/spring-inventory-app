package com.thenu.inventory.entity;

import java.time.LocalDateTime;

import com.thenu.inventory.entity.enums.StockLevel;
import com.thenu.inventory.exception.InsufficientStockException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "products")
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 30)
    private String sku;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 200)
    private String nameKana;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private Category category;

    @Column(nullable = false)
    private Integer unitPrice;

    @Column(nullable = false, columnDefinition = "TINYINT")
    private Integer taxRate = 10;

    @Column(nullable = false)
    private Integer stockQuantity = 0;
    
    @Column(nullable = false)
    private Integer reorderLevel = 0;

    @Column(nullable = false)
    private Boolean isActive = true;

    @Column(insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    // Getters and Setters
    public Integer getId() {
        return id;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getNameKana() {
        return nameKana;
    }

    public void setNameKana(String nameKana) {
        this.nameKana = nameKana;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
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

    public Integer getStockQuantity() {
        return stockQuantity;
    }

    // There is deliberately no setStockQuantity(): stock only changes through these
    // methods, so the rule "stock can't go negative" lives in one place.
    // The CHECK constraint chk_products_stock is the database-level backup.
    // Every call should be paired with a StockMovement record (done in the service layer).
    public void decreaseStock(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive: " + quantity);
        }
        if (quantity > stockQuantity) {
            throw new InsufficientStockException(sku, name, stockQuantity, quantity);
        }
        stockQuantity -= quantity;
    }

    public void increaseStock(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive: " + quantity);
        }
        stockQuantity += quantity;
    }

    // 棚卸調整: set the stock to the COUNTED quantity and return the difference
    // (counted - before: negative when items are missing, positive when more were found).
    // 0 means the books were right; the caller records a movement only for a non-zero difference.
    public int adjustStockTo(int counted) {
        if (counted < 0) {
            throw new IllegalArgumentException("counted quantity can't be negative: " + counted);
        }
        int difference = counted - stockQuantity;
        stockQuantity = counted;
        return difference;
    }

    // 在庫状態. THE rule for 在庫切れ / 要発注 / 適正; screens and the dashboard all ask here.
    // The same rule is written once more in SQL (ProductRepository.searchStock / stockSummary),
    // because the database has to filter and sort by it; StockListTest checks that the two agree.
    public StockLevel getStockLevel() {
        if (stockQuantity == 0) {
            return StockLevel.OUT;
        }
        if (stockQuantity <= reorderLevel) {      // AT the reorder point already means "order now"
            return StockLevel.LOW;
        }
        return StockLevel.OK;
    }

    public Integer getReorderLevel() {
        return reorderLevel;
    }

    public void setReorderLevel(Integer reorderLevel) {
        this.reorderLevel = reorderLevel;
    }

    public Boolean getIsActive() {
        return isActive;
    }

    public void setIsActive(Boolean isActive) {
        this.isActive = isActive;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
