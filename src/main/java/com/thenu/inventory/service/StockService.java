package com.thenu.inventory.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.thenu.inventory.entity.Product;
import com.thenu.inventory.entity.StockMovement;
import com.thenu.inventory.entity.enums.MovementReason;
import com.thenu.inventory.exception.InactiveProductException;
import com.thenu.inventory.exception.ProductNotFoundException;
import com.thenu.inventory.exception.StockChangedException;
import com.thenu.inventory.form.AdjustForm;
import com.thenu.inventory.form.ReceiveForm;
import com.thenu.inventory.form.StockSearchForm;
import com.thenu.inventory.repository.MovementHistoryRow;
import com.thenu.inventory.repository.ProductRepository;
import com.thenu.inventory.repository.StockMovementRepository;

/**
 * 在庫管理 (stock management): the stock list, 入荷 (receiving), 棚卸調整 (stock-count
 * adjustment) and the movement history (入出庫履歴).
 *
 * Kept apart from ProductService on purpose: ProductService edits the product MASTER
 * (name, price...) and never touches stock; this service is the only place that changes
 * stock outside of orders. Every change here follows the same three steps as an order:
 * lock the product, change the stock, record a movement.
 */
@Service
@Transactional(readOnly = true)
public class StockService {

    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;

    public StockService(ProductRepository productRepository,
                        StockMovementRepository stockMovementRepository) {
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
    }

    // ---------- reading ----------

    // 在庫一覧: one page of active products, most urgent first, each with its category
    public Page<Product> search(StockSearchForm criteria, Pageable pageable) {
        return productRepository.searchStock(criteria.getCategoryId(), criteria.getKeyword(),
                criteria.isLowOnly(), pageable);
    }

    // 在庫切れ N件・要発注 N件 (over all active products, not just the filtered ones)
    public StockSummary summary() {
        return productRepository.stockSummary();
    }

    // For the 入荷 screen header (no lock: only showing it)
    public Product findProduct(Integer productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }

    // 入出庫履歴: newest first, with 残高; reason null = every 区分
    public Page<MovementHistoryRow> history(Integer productId, MovementReason reason, Pageable pageable) {
        return stockMovementRepository.findHistory(productId, (reason == null) ? null : reason.name(), pageable);
    }

    // ---------- writing ----------

    /**
     * 入荷: stock in from a supplier, recorded as a PURCHASE movement (+quantity).
     *
     * Locked even though stock only goes UP: increaseStock() reads the stock, adds, and writes
     * it back. Two receipts that both read 20 before either writes would save 50 and 30, and one
     * receipt would vanish (a lost update / 更新の消失). With the lock the second one waits.
     * Only one product is locked, so this can never deadlock with an order.
     *
     * Inactive (廃番) products are refused: they're no longer purchased. Goods that arrive
     * anyway can be recorded by a 棚卸調整 with a note.
     */
    @Transactional
    public StockChange receive(Integer productId, ReceiveForm form) {
        Product product = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
        if (!product.getIsActive()) {
            throw new InactiveProductException(product.getSku(), product.getName());
        }

        int before = product.getStockQuantity();
        product.increaseStock(form.getQuantity());     // saved by dirty checking at commit
        stockMovementRepository.save(
                new StockMovement(product, form.getQuantity(), MovementReason.PURCHASE, form.getNote()));

        return new StockChange(product.getSku(), product.getName(), before, product.getStockQuantity());
    }

    /**
     * 棚卸調整: set the stock to the counted quantity, recorded as an ADJUST movement (+/- difference)
     * with the reason in the note.
     *
     * 1. Lock the product (the same pattern as everywhere else)
     * 2. Stale-screen check: the stock must still be what the screen showed (form.expectedStock).
     *    Under the lock, nothing can change it between this check and the save.
     * 3. adjustStockTo() works out the difference. 0 = the books were right: nothing is saved
     *    (and the CHECK constraint change_qty <> 0 would refuse a 0 movement anyway).
     *
     * Inactive (廃番) products CAN be adjusted: the goods physically exist, and this is how
     * goods that arrive for a discontinued product get recorded (入荷 refuses them).
     */
    @Transactional
    public StockChange adjust(Integer productId, AdjustForm form) {
        Product product = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId));

        int before = product.getStockQuantity();
        if (before != form.getExpectedStock()) {
            throw new StockChangedException(product.getSku(), form.getExpectedStock(), before);
        }

        int difference = product.adjustStockTo(form.getCountedQuantity());
        if (difference != 0) {
            stockMovementRepository.save(
                    new StockMovement(product, difference, MovementReason.ADJUST, form.getNote()));
        }

        return new StockChange(product.getSku(), product.getName(), before, product.getStockQuantity());
    }
}
