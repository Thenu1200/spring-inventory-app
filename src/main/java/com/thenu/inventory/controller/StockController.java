package com.thenu.inventory.controller;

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

import com.thenu.inventory.entity.Product;
import com.thenu.inventory.exception.InactiveProductException;
import com.thenu.inventory.form.ReceiveForm;
import com.thenu.inventory.form.StockSearchForm;
import com.thenu.inventory.service.CategoryService;
import com.thenu.inventory.service.StockChange;
import com.thenu.inventory.service.StockService;

@Controller
@RequestMapping("/stock")
public class StockController {

    private static final int PAGE_SIZE = 20;

    private final StockService stockService;
    private final CategoryService categoryService;
    private final MessageSource messageSource;

    public StockController(StockService stockService, CategoryService categoryService,
                           MessageSource messageSource) {
        this.stockService = stockService;
        this.categoryService = categoryService;
        this.messageSource = messageSource;
    }

    private String msg(String key, Object... args) {
        return messageSource.getMessage(key, args, null);
    }

    // ---------- 在庫一覧 (stock list) ----------

    // GET /stock?categoryId=1&keyword=ペン&lowOnly=true&page=0
    @GetMapping
    public String list(@ModelAttribute("searchForm") StockSearchForm searchForm,
                       @RequestParam(defaultValue = "0") int page,
                       Model model) {
        Page<Product> products = stockService.search(searchForm, PageRequest.of(Math.max(page, 0), PAGE_SIZE));
        model.addAttribute("products", products);
        model.addAttribute("summary", stockService.summary());
        model.addAttribute("categories", categoryService.findAll());
        model.addAttribute("pageLinkBase", pageLinkBase(searchForm));
        return "stock/list";
    }

    // "/stock?categoryId=1&lowOnly=true&page=": paging keeps the filters (same idea as the order list)
    private static String pageLinkBase(StockSearchForm f) {
        UriComponentsBuilder b = UriComponentsBuilder.fromPath("/stock");
        if (f.getCategoryId() != null) b.queryParam("categoryId", f.getCategoryId());
        if (f.getKeyword() != null)    b.queryParam("keyword", f.getKeyword());
        if (f.isLowOnly())             b.queryParam("lowOnly", true);
        b.queryParam("page", "");
        return b.encode().build().toUriString();
    }

    // ---------- 入荷登録 (receiving stock) ----------

    @GetMapping("/{productId}/receive")
    public String receiveForm(@PathVariable Integer productId, Model model, RedirectAttributes redirectAttributes) {
        Product product = stockService.findProduct(productId);     // unknown id → 404
        if (!product.getIsActive()) {
            // Not reachable from 在庫一覧 (it lists active products only), but a bookmark could get here
            redirectAttributes.addFlashAttribute("error", inactiveMessage(product.getName(), product.getSku()));
            return "redirect:/stock";
        }
        model.addAttribute("receiveForm", new ReceiveForm());
        model.addAttribute("product", product);
        return "stock/receive";
    }

    @PostMapping("/{productId}/receive")
    public String receive(@PathVariable Integer productId,
                          @Validated @ModelAttribute("receiveForm") ReceiveForm form,
                          BindingResult result,
                          Model model,
                          RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            model.addAttribute("product", stockService.findProduct(productId));
            return "stock/receive";
        }

        StockChange change;
        try {
            change = stockService.receive(productId, form);
        } catch (InactiveProductException e) {
            // Deactivated by someone else after this screen was opened
            redirectAttributes.addFlashAttribute("error", inactiveMessage(e.getProductName(), e.getSku()));
            return "redirect:/stock";
        }

        // PRG: back to the list, where the product's row now shows the new stock and status
        redirectAttributes.addFlashAttribute("message", msg("stock.receive.message.done",
                change.productName(), change.sku(), change.change(), change.before(), change.after()));
        return "redirect:/stock";
    }

    private String inactiveMessage(String productName, String sku) {
        return msg("stock.receive.error.inactive", productName, sku);
    }
}
