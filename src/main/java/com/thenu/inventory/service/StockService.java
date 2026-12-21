package com.thenu.inventory.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.thenu.inventory.entity.Product;
import com.thenu.inventory.form.StockSearchForm;
import com.thenu.inventory.repository.ProductRepository;

/**
 * 在庫管理 (stock management): the stock list now; 入荷 (receiving), 棚卸調整 (stock-count
 * adjustment) and the movement history come in the next steps.
 *
 * Kept apart from ProductService on purpose: ProductService edits the product MASTER
 * (name, price...) and never touches stock; this service is the only place that changes
 * stock outside of orders.
 */
@Service
@Transactional(readOnly = true)
public class StockService {

    private final ProductRepository productRepository;

    public StockService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    // 在庫一覧: one page of active products, most urgent first, each with its category
    public Page<Product> search(StockSearchForm criteria, Pageable pageable) {
        return productRepository.searchStock(criteria.getCategoryId(), criteria.getKeyword(),
                criteria.isLowOnly(), pageable);
    }

    // 在庫切れ N件・要発注 N件 (over all active products, not just the filtered ones)
    public StockSummary summary() {
        return productRepository.stockSummary();
    }
}
