package com.thenu.inventory.controller;

import org.springframework.context.MessageSource;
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

import com.thenu.inventory.entity.Customer;
import com.thenu.inventory.exception.DuplicateCustomerCodeException;
import com.thenu.inventory.form.CustomerForm;
import com.thenu.inventory.service.CustomerService;

@Controller
@RequestMapping("/customers")
public class CustomerController {

    private final CustomerService customerService;
    private final MessageSource messageSource;

    public CustomerController(CustomerService customerService, MessageSource messageSource) {
        this.customerService = customerService;
        this.messageSource = messageSource;
    }

    private String msg(String key) {
        return messageSource.getMessage(key, null, null);
    }

    // Everything the form template needs besides the form itself
    private String showForm(Model model) {
        model.addAttribute("prefectures", CustomerForm.PREFECTURES);
        return "customers/form";
    }

    // /customers and /customers?keyword=サン both come here
    @GetMapping
    public String list(@RequestParam(required = false) String keyword, Model model) {
        model.addAttribute("customers", customerService.search(keyword));
        model.addAttribute("keyword", keyword);   // keeps the text in the search box
        return "customers/list";
    }

    @GetMapping("/new")
    public String newCustomer(Model model) {
        model.addAttribute("customerForm", new CustomerForm());
        return showForm(model);
    }

    @PostMapping
    public String create(@Validated @ModelAttribute("customerForm") CustomerForm form,
                         BindingResult result,
                         Model model,
                         RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            return showForm(model); // show the form again with errors
        }
        try {
            customerService.create(form);
        } catch (DuplicateCustomerCodeException e) {
            result.rejectValue("customerCode", "customer.customerCode.duplicate");
            return showForm(model);
        }
        redirectAttributes.addFlashAttribute("message", msg("message.created"));
        return "redirect:/customers";
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Integer id, Model model) {
        Customer customer = customerService.findById(id);   // a bad id → CustomerNotFoundException (404)
        model.addAttribute("customerForm", CustomerForm.from(customer));
        model.addAttribute("customerId", id);
        return showForm(model);
    }

    @PostMapping("/{id}/edit")
    public String update(@PathVariable Integer id,
                         @Validated @ModelAttribute("customerForm") CustomerForm form,
                         BindingResult result,
                         Model model,
                         RedirectAttributes redirectAttributes) {
        model.addAttribute("customerId", id);   // needed if we show the form again
        if (result.hasErrors()) {
            return showForm(model);
        }
        try {
            customerService.update(id, form);
        } catch (DuplicateCustomerCodeException e) {
            result.rejectValue("customerCode", "customer.customerCode.duplicate");
            return showForm(model);
        }
        redirectAttributes.addFlashAttribute("message", msg("message.updated"));
        return "redirect:/customers";
    }

    // No delete: orders reference customers (ON DELETE RESTRICT), so customers are deactivated instead
    @PostMapping("/{id}/deactivate")
    public String deactivate(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        customerService.deactivate(id);
        redirectAttributes.addFlashAttribute("message", msg("customer.message.deactivated"));
        return "redirect:/customers";
    }

    @PostMapping("/{id}/activate")
    public String activate(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        customerService.activate(id);
        redirectAttributes.addFlashAttribute("message", msg("customer.message.activated"));
        return "redirect:/customers";
    }
}
