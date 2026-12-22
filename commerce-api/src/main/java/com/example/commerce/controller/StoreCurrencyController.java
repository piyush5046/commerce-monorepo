package com.example.commerce.controller;

import com.example.commerce.config.StoreCurrency;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/store/currency")
@CrossOrigin(origins = "http://localhost:4200")
public class StoreCurrencyController {
    private final StoreCurrency currency;

    public StoreCurrencyController(StoreCurrency currency) { this.currency = currency; }

    @GetMapping
    public CurrencyResponse current() { return new CurrencyResponse(currency.current()); }

    public record CurrencyResponse(String currency) {}
}
