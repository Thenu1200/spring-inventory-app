package com.thenu.inventory.controller;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.entity.Product;
import com.thenu.inventory.entity.enums.OrderStatus;
import com.thenu.inventory.exception.IllegalOrderStatusException;
import com.thenu.inventory.exception.InactiveCustomerException;
import com.thenu.inventory.exception.InactiveProductException;
import com.thenu.inventory.exception.InsufficientStockException;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.form.OrderSearchForm;
import com.thenu.inventory.service.CustomerService;
import com.thenu.inventory.service.OrderService;
import com.thenu.inventory.service.ProductService;

@Controller
@RequestMapping("/orders")
public class OrderController {

    private static final int PAGE_SIZE = 20;

    private final OrderService orderService;
    private final CustomerService customerService;
    private final ProductService productService;
    private final MessageSource messageSource;

    public OrderController(OrderService orderService, CustomerService customerService,
                           ProductService productService, MessageSource messageSource) {
        this.orderService = orderService;
        this.customerService = customerService;
        this.productService = productService;
        this.messageSource = messageSource;
    }

    private String msg(String key, Object... args) {
        return messageSource.getMessage(key, args, null);
    }

    // Everything the form needs besides the form itself
    private String showForm(OrderForm form, Model model) {
        if (form.getLines().isEmpty()) {           // never show a table with no rows
            form.getLines().add(new OrderLineForm());
        }
        model.addAttribute("customers", customerService.findActive());
        model.addAttribute("productGroups", groupByCategory(productService.findActiveWithCategory()));
        model.addAttribute("today", LocalDate.now());
        return "orders/form";
    }

    // Category name → its products, keeping the query's order (LinkedHashMap), for <optgroup>
    private static Map<String, List<Product>> groupByCategory(List<Product> products) {
        return products.stream().collect(Collectors.groupingBy(
                p -> p.getCategory().getName(), LinkedHashMap::new, Collectors.toList()));
    }

    // ---------- 受注一覧 (order list) ----------

    // GET /orders?status=RECEIVED&keyword=...&dateFrom=2026-12-01&dateTo=2026-12-20&page=1
    // The filters bind to OrderSearchForm; page is 0-based, as Spring Data counts.
    @GetMapping
    public String list(@ModelAttribute("searchForm") OrderSearchForm searchForm,
                       @RequestParam(defaultValue = "0") int page,
                       Model model) {
        Page<Order> orders = orderService.search(searchForm, PageRequest.of(Math.max(page, 0), PAGE_SIZE));
        model.addAttribute("orders", orders);
        model.addAttribute("statuses", OrderStatus.values());
        model.addAttribute("pageLinkBase", pageLinkBase(searchForm));
        return "orders/list";
    }

    // "/orders?status=RECEIVED&keyword=...&page=" : the paging links add the page number,
    // so moving to page 2 keeps the search. Empty filters are left out of the URL.
    private static String pageLinkBase(OrderSearchForm f) {
        UriComponentsBuilder b = UriComponentsBuilder.fromPath("/orders");
        if (f.getStatus() != null)   b.queryParam("status", f.getStatus().name());
        if (f.getKeyword() != null)  b.queryParam("keyword", f.getKeyword());
        if (f.getDateFrom() != null) b.queryParam("dateFrom", f.getDateFrom());
        if (f.getDateTo() != null)   b.queryParam("dateTo", f.getDateTo());
        b.queryParam("page", "");
        return b.encode().build().toUriString();
    }

    // ---------- 受注詳細 (order detail) ----------

    @GetMapping("/{id}")
    public String detail(@PathVariable Integer id, Model model) {
        Order order = orderService.findDetail(id);     // a bad id → OrderNotFoundException → 404
        model.addAttribute("order", order);
        model.addAttribute("tax", orderService.taxBreakdown(order));
        return "orders/detail";
    }

    // ---------- 出荷 / キャンセル (status changes, buttons on the detail page) ----------
    // POST, never GET: a GET must not change data (browsers prefetch links, crawlers follow them).
    // Both redirect back to the detail page (PRG), with a success or an error message.

    @PostMapping("/{id}/ship")
    public String ship(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        try {
            Order order = orderService.ship(id);
            redirectAttributes.addFlashAttribute("message", msg("order.message.shipped", order.getOrderNumber()));
        } catch (IllegalOrderStatusException e) {
            redirectAttributes.addFlashAttribute("error", statusError(e));
        }
        return "redirect:/orders/" + id;
    }

    @PostMapping("/{id}/cancel")
    public String cancel(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        try {
            Order order = orderService.cancel(id);
            redirectAttributes.addFlashAttribute("message", msg("order.message.cancelled", order.getOrderNumber()));
        } catch (IllegalOrderStatusException e) {
            redirectAttributes.addFlashAttribute("error", statusError(e));
        }
        return "redirect:/orders/" + id;
    }

    // e.g. 受注番号ORD-20261220-0001は既に「出荷済」のため、この操作はできません
    // (someone else changed it, or the page was old). Not a 500 error page: the user just sees the new status.
    private String statusError(IllegalOrderStatusException e) {
        return msg("order.error.statusChanged", e.getOrderNumber(), msg(e.getCurrentStatus().getMessageKey()));
    }

    // ---------- 受注登録 (order entry) ----------

    @GetMapping("/new")
    public String newOrder(Model model) {
        OrderForm form = OrderForm.withBlankLines();
        model.addAttribute("orderForm", form);
        return showForm(form, model);
    }

    @PostMapping
    public String create(@Validated @ModelAttribute("orderForm") OrderForm form,
                         BindingResult result,
                         Model model,
                         RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            return showForm(form, model);
        }

        Order order;
        try {
            order = orderService.placeOrder(form);
        } catch (InsufficientStockException e) {
            // Only the service can know this (stock changes all the time). The transaction has
            // already rolled back; show the form again, with the rows exactly as entered.
            result.reject("order.error.insufficientStock",
                    new Object[]{e.getProductName(), e.getSku(), e.getAvailable(), e.getRequested()}, null);
            return showForm(form, model);
        } catch (InactiveProductException e) {
            // Deactivated by someone else after this form was opened
            result.reject("order.error.inactiveProduct",
                    new Object[]{e.getProductName(), e.getSku()}, null);
            return showForm(form, model);
        } catch (InactiveCustomerException e) {
            result.rejectValue("customerId", "order.error.inactiveCustomer");
            return showForm(form, model);
        }

        // PRG: redirect, so pressing F5 can't place the same order twice.
        // The user lands on the new order's detail page to see what was created.
        redirectAttributes.addFlashAttribute("message", msg("order.message.placed", order.getOrderNumber()));
        return "redirect:/orders/" + order.getId();
    }
}
