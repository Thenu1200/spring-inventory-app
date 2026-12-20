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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.thenu.inventory.form.ProductForm;
import com.thenu.inventory.entity.Product;
import com.thenu.inventory.exception.DuplicateSkuException;
import com.thenu.inventory.service.CategoryService;
import com.thenu.inventory.service.ProductService;


@Controller
@RequestMapping("/products")
public class ProductController {

    private final ProductService productService;
    private final CategoryService categoryService;
    private final MessageSource messageSource;

    public ProductController(ProductService productService, CategoryService categoryService, MessageSource messageSource) {
        this.productService = productService;
        this.categoryService = categoryService;
        this.messageSource = messageSource;
    }

    private String msg(String key) {
        return messageSource.getMessage(key, null, null);
    }

    private String showForm(Model model) {
        model.addAttribute("categories", categoryService.findAll());
        return "products/form";
    }

    @PostMapping
    public String create(@Validated @ModelAttribute("productForm") ProductForm form,
                         BindingResult result,
                         RedirectAttributes redirectAttributes, 
                         Model model) {
        if (result.hasErrors()) {
            return showForm(model); // show the form again with errors
        }
        try {
            productService.create(form);
        } catch (DuplicateSkuException e) {
            result.rejectValue("sku", "product.sku.duplicate");
            return showForm(model);
        }
        redirectAttributes.addFlashAttribute("message", msg("message.created"));
        return "redirect:/products";
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("products", productService.findAllWithCategory());
        return "products/list";
    }

    @GetMapping("/new")
    public String newProduct(Model model) {
        model.addAttribute("productForm", new ProductForm());
        return showForm(model);
    }
    
    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Integer id, Model model) {
        Product product = productService.findById(id);   // a bad id → ProductNotFoundException
        model.addAttribute("productForm", ProductForm.from(product));
        model.addAttribute("productId", id);
        return showForm(model);
    }

    @PostMapping("/{id}/edit")
    public String update(@PathVariable Integer id,
                        @Validated @ModelAttribute("productForm") ProductForm form,
                        BindingResult result,
                        Model model,
                        RedirectAttributes redirectAttributes) {
        model.addAttribute("productId", id);   // needed if we show the form again
        if (result.hasErrors()) {
            return showForm(model);
        }
        try {
            productService.update(id, form);
        } catch (DuplicateSkuException e) {
            result.rejectValue("sku", "product.sku.duplicate");
            return showForm(model);
        }
        redirectAttributes.addFlashAttribute("message", msg("message.updated"));
        return "redirect:/products";
    }

    @PostMapping("/{id}/deactivate")
    public String deactivate(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        productService.deactivate(id);
        redirectAttributes.addFlashAttribute("message", msg("product.message.deactivated"));
        return "redirect:/products";
    }

    @PostMapping("/{id}/activate")
    public String activate(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        productService.activate(id);
        redirectAttributes.addFlashAttribute("message", msg("product.message.activated"));
        return "redirect:/products";
    }
}
