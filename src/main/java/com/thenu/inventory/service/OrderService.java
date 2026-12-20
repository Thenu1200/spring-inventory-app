package com.thenu.inventory.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.thenu.inventory.entity.Customer;
import com.thenu.inventory.entity.Order;
import com.thenu.inventory.entity.OrderItem;
import com.thenu.inventory.entity.Product;
import com.thenu.inventory.entity.StockMovement;
import com.thenu.inventory.entity.enums.MovementReason;
import com.thenu.inventory.exception.CustomerNotFoundException;
import com.thenu.inventory.exception.InactiveCustomerException;
import com.thenu.inventory.exception.InactiveProductException;
import com.thenu.inventory.exception.OrderNotFoundException;
import com.thenu.inventory.exception.ProductNotFoundException;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.form.OrderSearchForm;
import com.thenu.inventory.repository.CustomerRepository;
import com.thenu.inventory.repository.OrderRepository;
import com.thenu.inventory.repository.ProductRepository;
import com.thenu.inventory.repository.StockMovementRepository;

@Service
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final TaxCalculator taxCalculator;
    private final OrderNumberGenerator orderNumberGenerator;

    public OrderService(OrderRepository orderRepository,
                        CustomerRepository customerRepository,
                        ProductRepository productRepository,
                        StockMovementRepository stockMovementRepository,
                        TaxCalculator taxCalculator,
                        OrderNumberGenerator orderNumberGenerator) {
        this.orderRepository = orderRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.taxCalculator = taxCalculator;
        this.orderNumberGenerator = orderNumberGenerator;
    }

    // ---------- reading (the class default: readOnly = true) ----------

    // 受注一覧: one page of orders matching the filters, each with its customer (one query + a count)
    public Page<Order> search(OrderSearchForm criteria, Pageable pageable) {
        return orderRepository.search(criteria.getStatus(), criteria.getKeyword(),
                criteria.getOrderedFrom(), criteria.getOrderedBefore(), pageable);
    }

    // 受注詳細: the order with its customer, items and products (one query)
    public Order findDetail(Integer id) {
        return orderRepository.findDetailById(id)
                .orElseThrow(() -> new OrderNotFoundException(id));
    }

    // Subtotal and tax per tax rate (10%対象 / 8%対象), as an invoice (適格請求書) shows them.
    // The items keep the price and tax rate from the time of the order, so this always gives
    // the same result as when the order was placed, even if a product's price changes later.
    public TaxResult taxBreakdown(Order order) {
        return taxCalculator.calculate(order.getItems());
    }

    // ---------- writing ----------

    /**
     * 受注登録: creates the order, its items, takes the stock out and records the movements.
     *
     * One transaction: if anything fails (e.g. InsufficientStockException on the last line),
     * NOTHING is saved, including stock already taken out for earlier lines.
     * The exceptions here all extend RuntimeException; @Transactional only rolls back
     * for unchecked exceptions by default, not for checked ones.
     */
    @Transactional
    public Order placeOrder(OrderForm form) {
        // 1. Customer: must exist and be active
        Customer customer = customerRepository.findById(form.getCustomerId())
                .orElseThrow(() -> new CustomerNotFoundException(form.getCustomerId()));
        if (!customer.getIsActive()) {
            throw new InactiveCustomerException(customer.getCustomerCode());
        }

        // The form validates these too; the service checks again because it must never
        // trust its caller (another screen, a batch job, a test...)
        List<OrderLineForm> lines = form.getFilledLines();
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("An order needs at least one line");
        }
        if (!form.isNoDuplicateProducts()) {
            throw new IllegalArgumentException("The same product appears on more than one line");
        }

        // 2. Lock every product on the order (SELECT ... FOR UPDATE), in ascending id order.
        //    Locking: another order for the same product waits here until this one commits,
        //             then sees the reduced stock (no lost updates, no overselling).
        //    Id order: if order A locked ペン then 緑茶 while order B locked 緑茶 then ペン,
        //             each would wait for the other forever (a deadlock). A fixed order prevents it.
        Map<Integer, Product> products = new HashMap<>();
        lines.stream()
                .map(OrderLineForm::getProductId)
                .sorted()
                .forEach(id -> products.put(id, loadProductForOrder(id)));

        // 3. The order header
        LocalDateTime now = LocalDateTime.now();
        Order order = new Order();
        order.setCustomer(customer);
        order.setOrderDate(now);
        order.setCustomerPoNumber(form.getCustomerPoNumber());
        order.setRequestedDeliveryDate(form.getRequestedDeliveryDate());
        order.copyShippingAddressFrom(customer);

        // 4. One item per line, in the order the user entered them.
        //    decreaseStock() throws InsufficientStockException if stock is short;
        //    the stock changes are saved by dirty checking (no productRepository.save needed)
        for (OrderLineForm line : lines) {
            Product product = products.get(line.getProductId());
            if (!product.getIsActive()) {
                throw new InactiveProductException(product.getSku(), product.getName());
            }
            product.decreaseStock(line.getQuantity());
            order.addItem(new OrderItem(product, line.getQuantity()));
        }

        // 5. Tax: per rate, rounded down (TaxCalculator)
        TaxResult tax = taxCalculator.calculate(order.getItems());
        order.applyAmounts(tax.subtotal(), tax.taxAmount());

        // 6. Order number, taken LAST: only orders that passed every check use up a number,
        //    and the counter row is always locked after the products (a fixed lock order again)
        order.setOrderNumber(orderNumberGenerator.next(now.toLocalDate()));

        // 7. Save the order; cascade = ALL saves the items with it
        Order saved = orderRepository.save(order);

        // 8. Stock history: one ORDER movement (negative) per line
        List<StockMovement> movements = saved.getItems().stream()
                .map(item -> new StockMovement(item.getProduct(), -item.getQuantity(), MovementReason.ORDER, saved))
                .toList();
        stockMovementRepository.saveAll(movements);

        return saved;
    }

    /**
     * 出荷: 受付 → 出荷済. Only the status changes; the stock was taken out when the order was placed.
     * Throws IllegalOrderStatusException if the order isn't 受付 (already shipped or cancelled).
     */
    @Transactional
    public Order ship(Integer orderId) {
        Order order = loadOrderForUpdate(orderId);
        order.ship();                  // saved by dirty checking at commit
        return order;
    }

    /**
     * キャンセル: 受付 → キャンセル, and the stock goes back.
     *
     * Lock order: the order row first, then the products in ascending id order
     * (the same product order as placeOrder, so the two can't deadlock each other).
     *
     * The history is append-only: the ORDER movements stay, and new CANCEL movements (+qty)
     * are added, like a reversing entry (赤伝) in accounting. The amounts stay on the order
     * as a record of what was agreed.
     */
    @Transactional
    public Order cancel(Integer orderId) {
        // 1. Lock the order; a second cancel of the same order waits here
        Order order = loadOrderForUpdate(orderId);

        // 2. Check and change the status BEFORE touching stock: if this throws, nothing has changed
        order.cancel();

        // 3. Lock the products (ascending id). getProduct().getId() reads the id from the lazy
        //    proxy without a query; findByIdForUpdate then loads it with SELECT ... FOR UPDATE.
        Map<Integer, Product> products = new HashMap<>();
        order.getItems().stream()
                .map(item -> item.getProduct().getId())
                .sorted()
                .forEach(id -> products.put(id, loadProductForOrder(id)));

        // 4. Return the stock, one CANCEL movement (positive) per item.
        //    No is_active check: a product discontinued since the order still gets its stock back.
        List<StockMovement> movements = new ArrayList<>();
        for (OrderItem item : order.getItems()) {
            Product product = products.get(item.getProduct().getId());
            product.increaseStock(item.getQuantity());
            movements.add(new StockMovement(product, item.getQuantity(), MovementReason.CANCEL, order));
        }
        stockMovementRepository.saveAll(movements);

        return order;
    }

    // The ONE place an order is loaded for a status change: with a row lock
    private Order loadOrderForUpdate(Integer orderId) {
        return orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));
    }

    // The ONE place products are loaded for an order: with a row lock (SELECT ... FOR UPDATE)
    private Product loadProductForOrder(Integer productId) {
        return productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }
}
