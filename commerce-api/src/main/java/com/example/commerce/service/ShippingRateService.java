package com.example.commerce.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ShippingRateService {

    private final BigDecimal defaultRate;
    private final BigDecimal freeShippingThreshold;
    private final Map<String, BigDecimal> locationRates;

    public ShippingRateService(
        @Value("${app.shipping.default-rate:0.00}") BigDecimal defaultRate,
        @Value("${app.shipping.rates:}") String configuredRates,
        @Value("${app.shipping.free-over-subtotal:}") String configuredFreeShippingThreshold
    ) {
        this.defaultRate = validateAmount(defaultRate, "default shipping rate");
        this.freeShippingThreshold = configuredFreeShippingThreshold.isBlank()
            ? null
            : validateAmount(new BigDecimal(configuredFreeShippingThreshold.trim()), "free shipping threshold");
        this.locationRates = parseRates(configuredRates);
    }

    public BigDecimal calculate(String country, String region, BigDecimal discountedSubtotal) {
        if (freeShippingThreshold != null && discountedSubtotal.compareTo(freeShippingThreshold) >= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal rate = locationRates.get(locationKey(country, region));
        if (rate == null) rate = locationRates.get(locationKey(country, null));
        if (rate == null) rate = defaultRate;
        return rate.setScale(2, RoundingMode.HALF_UP);
    }

    private Map<String, BigDecimal> parseRates(String configuredRates) {
        Map<String, BigDecimal> rates = new HashMap<>();
        if (configuredRates == null || configuredRates.isBlank()) return Map.copyOf(rates);

        for (String entry : configuredRates.split(",")) {
            String[] pair = entry.trim().split("=", 2);
            if (pair.length != 2 || pair[0].isBlank()) {
                throw new IllegalArgumentException("Shipping rates must use LOCATION=AMOUNT entries");
            }
            String key = pair[0].trim().toUpperCase(Locale.ROOT);
            if (rates.putIfAbsent(key, validateAmount(new BigDecimal(pair[1].trim()), "shipping rate")) != null) {
                throw new IllegalArgumentException("Duplicate shipping rate for location: " + key);
            }
        }
        return Map.copyOf(rates);
    }

    private String locationKey(String country, String region) {
        String normalizedCountry = country == null ? "" : country.trim().toUpperCase(Locale.ROOT);
        if (region == null || region.isBlank()) return normalizedCountry;
        return normalizedCountry + "-" + region.trim().toUpperCase(Locale.ROOT);
    }

    private BigDecimal validateAmount(BigDecimal amount, String label) {
        if (amount == null || amount.signum() < 0 || amount.scale() > 2) {
            throw new IllegalArgumentException("The " + label + " must be a non-negative amount with at most two decimals");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
}