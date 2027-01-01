package com.example.commerce.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SpaController {

    @GetMapping({"/", "/login", "/register", "/checkout", "/guest-orders", "/claim-guest-order", "/orders", "/orders/{id}/receipt", "/admin/orders", "/admin/fulfillment", "/admin/inventory", "/admin/inventory/history", "/admin/inventory/cycle-counts", "/admin/purchase-orders", "/admin/purchase-orders/invoice-discrepancies", "/admin/sales", "/admin/notifications", "/admin/suppliers", "/products/{id}"})
    public String forwardToAngular() {
        return "forward:/index.html";
    }
}
