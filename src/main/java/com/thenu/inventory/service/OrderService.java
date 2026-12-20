package com.thenu.inventory.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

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
import com.thenu.inventory.exception.ProductNotFoundException;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.repository.CustomerRepository;
import com.thenu.inventory.repository.OrderRepository;
import com.thenu.inventory.repository.ProductRepository;
import com.thenu.inventory.repository.StockMovementRepository;

@Service
@Transactional(readOnly = true)
public class OrderService {

    private static final DateTimeFormatter ORDER_NUMBER_DATE = DateTimeFormatter.BASIC_ISO_DATE; // 20261221

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final TaxCalculator taxCalculator;

    public OrderService(OrderRepository orderRepository,
                        CustomerRepository customerRepository,
                        ProductRepository productRepository,
                        StockMovementRepository stockMovementRepository,
                        TaxCalculator taxCalculator) {
        this.orderRepository = orderRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.taxCalculator = taxCalculator;
    }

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

        // 2. The order header
        LocalDateTime now = LocalDateTime.now();
        Order order = new Order();
        order.setCustomer(customer);
        order.setOrderDate(now);
        order.setOrderNumber(nextOrderNumber(now.toLocalDate()));
        order.setCustomerPoNumber(form.getCustomerPoNumber());
        order.setRequestedDeliveryDate(form.getRequestedDeliveryDate());
        order.copyShippingAddressFrom(customer);

        // 3. One item per line. decreaseStock() throws InsufficientStockException if stock is short;
        //    the stock changes are saved by dirty checking (no productRepository.save needed)
        for (OrderLineForm line : lines) {
            Product product = loadProductForOrder(line.getProductId());
            if (!product.getIsActive()) {
                throw new InactiveProductException(product.getSku(), product.getName());
            }
            product.decreaseStock(line.getQuantity());
            order.addItem(new OrderItem(product, line.getQuantity()));
        }

        // 4. Tax: per rate, rounded down (TaxCalculator)
        TaxResult tax = taxCalculator.calculate(order.getItems());
        order.applyAmounts(tax.subtotal(), tax.taxAmount());

        // 5. Save the order; cascade = ALL saves the items with it
        Order saved = orderRepository.save(order);

        // 6. Stock history: one ORDER movement (negative) per line
        List<StockMovement> movements = saved.getItems().stream()
                .map(item -> new StockMovement(item.getProduct(), -item.getQuantity(), MovementReason.ORDER, saved))
                .toList();
        stockMovementRepository.saveAll(movements);

        return saved;
    }

    // The ONE place products are loaded for an order.
    // Step 5-4 replaces findById with a locking query (SELECT ... FOR UPDATE)
    // so two orders can't both take the last item.
    private Product loadProductForOrder(Integer productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }

    // ORD-yyyyMMdd-NNNN: today's highest number + 1, starting at 0001.
    // Two orders at the same instant could compute the same number; the UNIQUE
    // constraint on orders.order_number rejects the second, so a duplicate is never saved.
    String nextOrderNumber(LocalDate date) {
        String prefix = "ORD-" + date.format(ORDER_NUMBER_DATE) + "-";
        int next = orderRepository.findTopByOrderNumberStartingWithOrderByOrderNumberDesc(prefix)
                .map(last -> Integer.parseInt(last.getOrderNumber().substring(prefix.length())) + 1)
                .orElse(1);
        return prefix + String.format("%04d", next);
    }
}
