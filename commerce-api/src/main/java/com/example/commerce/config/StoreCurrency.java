package com.example.commerce.config;

import com.example.commerce.entity.Order;
import com.example.commerce.exception.InvalidOrderStatusException;
import java.util.Currency;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StoreCurrency {
    private final String current;

    public StoreCurrency(@Value("${app.stripe.currency:usd}") String configured) {
        this.current = normalize(configured);
    }

    public String current() { return current; }

    public static String normalize(String value) {
        if (value == null || !value.matches("[A-Za-z]{3}")) {
            throw new IllegalArgumentException("Currency must be a three-letter ISO 4217 code.");
        }
        String code = value.toUpperCase(Locale.ROOT);
        Currency currency = Currency.getInstance(code);
        if (currency.getDefaultFractionDigits() != 2) {
            throw new IllegalArgumentException("Only currencies with two decimal places are supported.");
        }
        return code;
    }

    public static String required(Order order) {
        if (order.getCurrency() == null) {
            throw new InvalidOrderStatusException(
                "Order currency is unknown. An administrator must verify and reconcile it first.");
        }
        return order.getCurrency();
    }
}
