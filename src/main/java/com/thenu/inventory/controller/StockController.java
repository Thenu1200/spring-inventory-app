package com.thenu.inventory.controller;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;

import com.thenu.inventory.entity.Product;
import com.thenu.inventory.form.StockSearchForm;
import com.thenu.inventory.service.CategoryService;
import com.thenu.inventory.service.StockService;

@Controller
@RequestMapping("/stock")
public class StockController {

    private static final int PAGE_SIZE = 20;

    private final StockService stockService;
    private final CategoryService categoryService;

    public StockController(StockService stockService, CategoryService categoryService) {
        this.stockService = stockService;
        this.categoryService = categoryService;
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
}
