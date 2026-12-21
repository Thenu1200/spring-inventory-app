package com.thenu.inventory.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.thenu.inventory.service.DashboardService;

@Controller
public class HomeController {

    private final DashboardService dashboardService;

    public HomeController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    // ダッシュボード: the first screen after opening the app
    @GetMapping("/")
    public String index(Model model) {
        model.addAttribute("dashboard", dashboardService.load());
        return "index";
    }
}
