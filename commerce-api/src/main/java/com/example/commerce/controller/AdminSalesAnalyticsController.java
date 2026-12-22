package com.example.commerce.controller;

import com.example.commerce.service.SalesAnalyticsService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/sales")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminSalesAnalyticsController {
    private final SalesAnalyticsService sales;

    public AdminSalesAnalyticsController(SalesAnalyticsService sales) {
        this.sales = sales;
    }

    @GetMapping
    public SalesAnalyticsService.Dashboard dashboard(
        @RequestParam String from,
        @RequestParam String to
    ) {
        LocalDate start = parseDate(from);
        LocalDate end = parseDate(to);
        if (start.isAfter(end) || start.getYear() < 1 || end.getYear() > 9998) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sales date range");
        }
        return sales.dashboard(start, end);
    }

    @GetMapping("/currencies")
    public SalesAnalyticsService.CurrencyDashboard byCurrency(@RequestParam String from, @RequestParam String to) {
        LocalDate start = parseDate(from);
        LocalDate end = parseDate(to);
        if (start.isAfter(end) || start.getYear() < 1 || end.getYear() > 9998) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sales date range");
        }
        return sales.byCurrency(start, end);
    }

    private LocalDate parseDate(String value) {
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dates must use YYYY-MM-DD");
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sales date", error);
        }
    }
}
