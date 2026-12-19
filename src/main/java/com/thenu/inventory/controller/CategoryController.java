package com.thenu.inventory.controller;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.thenu.inventory.exception.CategoryInUseException;
import com.thenu.inventory.exception.DuplicateCategoryNameException;
import com.thenu.inventory.form.CategoryForm;
import com.thenu.inventory.service.CategoryService;
import org.springframework.web.bind.annotation.GetMapping;




@Controller
@RequestMapping("/categories")
public class CategoryController {
    
    private final CategoryService categoryService;
    private final MessageSource messageSource;

    public CategoryController(CategoryService categoryService, MessageSource messageSource) {
        this.categoryService = categoryService;
        this.messageSource = messageSource;
    }

    private String msg(String key) {
        return messageSource.getMessage(key, null, LocaleContextHolder.getLocale());
    }
    
    @PostMapping
    public String create(@Validated @ModelAttribute("categoryForm") CategoryForm form, 
                            BindingResult result, RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            return "categories/form"; // show the form again with errors
        }
        try {
            categoryService.create(form);
        } catch (DuplicateCategoryNameException e) {
            result.rejectValue("name", "category.name.duplicate");
            return "categories/form";
        }
        redirectAttributes.addFlashAttribute("message", msg("message.created"));
        return "redirect:/categories";
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("categories", categoryService.findAll());
        return "categories/list";
    }

    @GetMapping("/new")
    public String newForm(Model model) {
        model.addAttribute("categoryForm", new CategoryForm());
        return "categories/form";
    }
    
    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Integer id, Model model) {
        var category = categoryService.findById(id);
        var form = new CategoryForm();
        form.setName(category.getName());
        model.addAttribute("categoryForm", form);
        model.addAttribute("categoryId", id);
        return "categories/form";
    }
    
    @PostMapping("/{id}/edit")
    public String update(@PathVariable Integer id,
                            @Validated @ModelAttribute("categoryForm") CategoryForm form,
                            BindingResult result,
                            RedirectAttributes redirectAttributes,
                            Model model) {
            if (result.hasErrors()) {
                return "categories/form"; // show the form again with errors
            }
            try {
                categoryService.update(id, form);
            } catch (DuplicateCategoryNameException e) {
                result.rejectValue("name", "category.name.duplicate");
                model.addAttribute("categoryId", id);
                return "categories/form";
            }
            redirectAttributes.addFlashAttribute("message", msg("message.updated"));
            model.addAttribute("categoryId", id);
            return "redirect:/categories";
        }
        
        
    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        try {
            categoryService.delete(id);
            redirectAttributes.addFlashAttribute("message", msg("message.deleted"));
        } catch (CategoryInUseException e) {
            redirectAttributes.addFlashAttribute("error", msg("category.error.inUse"));
        }
        return "redirect:/categories";
    }
}
