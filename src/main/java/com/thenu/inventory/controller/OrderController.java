package com.thenu.inventory.controller;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.entity.Product;
import com.thenu.inventory.exception.InactiveCustomerException;
import com.thenu.inventory.exception.InactiveProductException;
import com.thenu.inventory.exception.InsufficientStockException;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.service.CustomerService;
import com.thenu.inventory.service.OrderService;
import com.thenu.inventory.service.ProductService;

@Controller
@RequestMapping("/orders")
public class OrderController {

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
        // 5-6 will redirect to the new order's detail page instead.
        redirectAttributes.addFlashAttribute("message", msg("order.message.placed", order.getOrderNumber()));
        return "redirect:/orders/new";
    }
}
