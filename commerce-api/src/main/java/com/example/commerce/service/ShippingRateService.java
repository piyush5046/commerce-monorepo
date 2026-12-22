package com.example.commerce.service;

import com.example.commerce.dto.ShippingOptionDTO;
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
    private final BigDecimal expressDefaultRate;
    private final BigDecimal freeShippingThreshold;
    private final Map<String, BigDecimal> locationRates;

    public ShippingRateService(
        @Value("${app.shipping.default-rate:0.00}") BigDecimal defaultRate,
        @Value("${app.shipping.rates:}") String configuredRates,
        @Value("${app.shipping.free-over-subtotal:}") String configuredFreeShippingThreshold,
        @Value("${app.shipping.express-default-rate:}") String configuredExpressDefaultRate
    ) {
        this.defaultRate = validateAmount(defaultRate, "default shipping rate");
        this.expressDefaultRate = configuredExpressDefaultRate.isBlank()
            ? this.defaultRate
            : validateAmount(new BigDecimal(configuredExpressDefaultRate.trim()), "express shipping rate");
        this.freeShippingThreshold = configuredFreeShippingThreshold.isBlank()
            ? null
            : validateAmount(new BigDecimal(configuredFreeShippingThreshold.trim()), "free shipping threshold");
        this.locationRates = parseRates(configuredRates);
    }

    public BigDecimal calculate(String country, String region, BigDecimal discountedSubtotal) {
        return calculate(country, region, discountedSubtotal, "STANDARD");
    }

    public BigDecimal calculate(String country, String region, BigDecimal discountedSubtotal, String optionCode) {
        String normalizedOption = normalizeOption(optionCode);
        if (freeShippingThreshold != null && discountedSubtotal.compareTo(freeShippingThreshold) >= 0) {
            if ("STANDARD".equals(normalizedOption)) {
                return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            }
        }

        BigDecimal rate = locationRates.get(locationKey(country, region, normalizedOption));
        if (rate == null) rate = locationRates.get(locationKey(country, null, normalizedOption));
        if (rate == null && "STANDARD".equals(normalizedOption)) {
            rate = locationRates.get(locationKey(country, region));
            if (rate == null) rate = locationRates.get(locationKey(country, null));
        }
        if (rate == null) rate = "EXPRESS".equals(normalizedOption) ? expressDefaultRate : defaultRate;
        return rate.setScale(2, RoundingMode.HALF_UP);
    }

    public java.util.List<ShippingOptionDTO> options(String country, String region, BigDecimal discountedSubtotal) {
        return java.util.List.of(
            new ShippingOptionDTO(
                "STANDARD",
                "Standard shipping",
                calculate(country, region, discountedSubtotal, "STANDARD")
            ),
            new ShippingOptionDTO(
                "EXPRESS",
                "Express shipping",
                calculate(country, region, discountedSubtotal, "EXPRESS")
            )
        );
    }

    private String normalizeOption(String optionCode) {
        String normalized = optionCode == null || optionCode.isBlank()
            ? "STANDARD"
            : optionCode.trim().toUpperCase(Locale.ROOT);
        if (!"STANDARD".equals(normalized) && !"EXPRESS".equals(normalized)) {
            throw new IllegalArgumentException("Unsupported shipping option: " + optionCode);
        }
        return normalized;
    }

    public String normalizeOptionCode(String optionCode) {
        return normalizeOption(optionCode);
    }

    private String locationKey(String country, String region, String option) {
        return locationKey(country, region) + ":" + option;
    }

    private Map<String, BigDecimal> parseRates(String configuredRates) {
        Map<String, BigDecimal> rates = new HashMap<>();
        if (configuredRates == null || configuredRates.isBlank()) return Map.copyOf(rates);

        for (String entry : configuredRates.split(",")) {
            String[] pair = entry.trim().split("=", 2);
            if (pair.length != 2 || pair[0].isBlank()) {
                throw new IllegalArgumentException("Shipping rates must use LOCATION[:OPTION]=AMOUNT entries");
            }
            String[] locationAndOption = pair[0].trim().split(":", 2);
            String location = locationAndOption[0].trim().toUpperCase(Locale.ROOT);
            String option = locationAndOption.length == 2 ? normalizeOption(locationAndOption[1]) : "STANDARD";
            String key = location + (locationAndOption.length == 2 ? ":" + option : "");
            if (rates.putIfAbsent(key, validateAmount(new BigDecimal(pair[1].trim()), "shipping rate")) != null) {
                throw new IllegalArgumentException("Duplicate shipping rate for location and option: " + key);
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