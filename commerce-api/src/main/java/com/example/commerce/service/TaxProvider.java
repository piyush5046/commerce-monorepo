package com.example.commerce.service;

import java.math.BigDecimal;

public interface TaxProvider {

    TaxQuote calculate(TaxRequest request);

    record TaxRequest(
        BigDecimal taxableMerchandiseAmount,
        BigDecimal shippingAmount,
        String street,
        String city,
        String region,
        String postalCode,
        String country
    ) {}

    record TaxQuote(BigDecimal amount, BigDecimal effectiveRate) {}
}