package com.example.commerce.service;

import java.math.BigDecimal;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.tax.provider", havingValue = "none", matchIfMissing = true)
public class NoTaxProvider implements TaxProvider {

    @Override
    public TaxQuote calculate(TaxRequest request) {
        return new TaxQuote(BigDecimal.ZERO.setScale(2), BigDecimal.ZERO);
    }
}