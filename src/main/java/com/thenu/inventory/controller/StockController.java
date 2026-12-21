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
import com.thenu.inventory.entity.enums.MovementReason;
import com.thenu.inventory.exception.InactiveProductException;
import com.thenu.inventory.exception.StockChangedException;
import com.thenu.inventory.form.AdjustForm;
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

    // ---------- 入出庫履歴 (movement history) ----------

    // GET /stock/4/movements?reason=ADJUST&page=1   (reason empty or missing = every 区分)
    @GetMapping("/{productId}/movements")
    public String movements(@PathVariable Integer productId,
                            @RequestParam(required = false) MovementReason reason,
                            @RequestParam(defaultValue = "0") int page,
                            Model model) {
        Product product = stockService.findProduct(productId);     // unknown id → 404
        model.addAttribute("product", product);
        model.addAttribute("movements",
                stockService.history(productId, reason, PageRequest.of(Math.max(page, 0), PAGE_SIZE)));
        model.addAttribute("reasons", MovementReason.values());
        model.addAttribute("reason", reason);
        model.addAttribute("pageLinkBase", historyLinkBase(productId, reason));
        return "stock/movements";
    }

    // "/stock/4/movements?reason=ADJUST&page=": paging keeps the 区分 filter
    private static String historyLinkBase(Integer productId, MovementReason reason) {
        UriComponentsBuilder b = UriComponentsBuilder.fromPath("/stock/{id}/movements");
        if (reason != null) b.queryParam("reason", reason.name());
        b.queryParam("page", "");
        return b.buildAndExpand(productId).encode().toUriString();
    }

    // ---------- 棚卸調整 (stock-count adjustment): 入力 → 確認 → 完了 ----------
    //
    //   GET  /stock/{id}/adjust                 ① 入力: shows the book stock, asks for the count and reason
    //   POST /stock/{id}/adjust/confirm         ② 確認: validates, shows the difference, saves NOTHING
    //   POST /stock/{id}/adjust   (back)        「修正する」: back to ① with the values kept
    //   POST /stock/{id}/adjust                 ③ 確定: saves, then PRG to 在庫一覧 (完了 = the message)

    @GetMapping("/{productId}/adjust")
    public String adjustForm(@PathVariable Integer productId, Model model) {
        Product product = stockService.findProduct(productId);     // unknown id → 404
        AdjustForm form = new AdjustForm();
        form.setExpectedStock(product.getStockQuantity());          // remembered in a hidden field
        model.addAttribute("adjustForm", form);
        model.addAttribute("product", product);
        return "stock/adjust";
    }

    @PostMapping("/{productId}/adjust/confirm")
    public String adjustConfirm(@PathVariable Integer productId,
                                @Validated @ModelAttribute("adjustForm") AdjustForm form,
                                BindingResult result,
                                Model model) {
        Product product = stockService.findProduct(productId);
        model.addAttribute("product", product);
        if (result.hasErrors()) {
            return "stock/adjust";
        }
        // Check here too, so nobody confirms a difference that is already wrong.
        // (The real check is in the service, under the lock, at 確定.)
        if (!product.getStockQuantity().equals(form.getExpectedStock())) {
            return staleScreen(form, result, form.getExpectedStock(), product.getStockQuantity());
        }
        return "stock/adjust-confirm";
    }

    // 「修正する」 on the confirm screen: the button has name="back", so this mapping wins
    @PostMapping(value = "/{productId}/adjust", params = "back")
    public String adjustBack(@PathVariable Integer productId,
                             @ModelAttribute("adjustForm") AdjustForm form,
                             Model model) {
        model.addAttribute("product", stockService.findProduct(productId));
        return "stock/adjust";
    }

    @PostMapping("/{productId}/adjust")
    public String adjust(@PathVariable Integer productId,
                         @Validated @ModelAttribute("adjustForm") AdjustForm form,
                         BindingResult result,
                         Model model,
                         RedirectAttributes redirectAttributes) {
        // Validated again: on the confirm screen the values were hidden fields, which can be edited
        if (result.hasErrors()) {
            model.addAttribute("product", stockService.findProduct(productId));
            return "stock/adjust";
        }

        StockChange change;
        try {
            change = stockService.adjust(productId, form);
        } catch (StockChangedException e) {
            model.addAttribute("product", stockService.findProduct(productId));
            return staleScreen(form, result, e.getExpected(), e.getActual());
        }

        String message = (change.change() == 0)
                ? msg("stock.adjust.message.noDifference", change.productName(), change.sku())
                : msg("stock.adjust.message.done", change.productName(), change.sku(),
                      change.before(), change.after(), signed(change.change()));
        redirectAttributes.addFlashAttribute("message", message);
        return "redirect:/stock";
    }

    // Back to ① with an error, and the hidden expectedStock updated to the CURRENT stock:
    // the screen now shows the new number, and the user decides whether their count still holds.
    private String staleScreen(AdjustForm form, BindingResult result, int shown, int current) {
        result.reject("stock.adjust.error.changed", new Object[]{shown, current}, null);
        form.setExpectedStock(current);
        return "stock/adjust";
    }

    // +2 / -2 (a difference always shows its sign)
    private static String signed(int n) {
        return (n > 0) ? "+" + n : String.valueOf(n);
    }
}
