package com.example.commerce.controller;

import com.example.commerce.dto.OrderSearchFilter;
import com.example.commerce.service.OrderCsvExportService;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/orders")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminOrderExportController {
    private final OrderCsvExportService export;

    public AdminOrderExportController(OrderCsvExportService export) {
        this.export = export;
    }

    @GetMapping("/export")
    public void export(@RequestParam(defaultValue = "") String q,
        @RequestParam(defaultValue = "") String status,
        @RequestParam(defaultValue = "") String paymentStatus,
        @RequestParam(defaultValue = "") String from,
        @RequestParam(defaultValue = "") String to,
        HttpServletResponse response) throws IOException {
        OrderSearchFilter filter = OrderSearchFilter.parse(q, status, paymentStatus, from, to);
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"orders.csv\"");
        response.setHeader("Cache-Control", "no-store");
        export.write(filter, response.getOutputStream());
    }
}
