package com.example.commerce.util;

import com.example.commerce.config.StoreCurrency;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class PurchaseOrderCosts {
    private static final BigDecimal MAX_COST = new BigDecimal("9999999999.99");

    private PurchaseOrderCosts() {}

    public static String currency(String value) {
        if (value == null) return null;
        try {
            return StoreCurrency.normalize(value);
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cost currency: " + error.getMessage());
        }
    }

    public static BigDecimal unitCost(BigDecimal value) {
        if (value == null) return null;
        if (value.signum() < 0 || value.compareTo(MAX_COST) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unit cost must be between 0 and 9999999999.99");
        }
        try {
            return value.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unit cost must have at most two decimal places", error);
        }
    }

    public static void requireCurrency(String currency, Collection<BigDecimal> costs) {
        if (currency == null && costs.stream().anyMatch(cost -> cost != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A currency is required when a unit cost is provided");
        }
    }

    public static String amount(BigDecimal cost, Integer quantity) {
        return cost == null || quantity == null ? null : cost.multiply(BigDecimal.valueOf(quantity)).toPlainString();
    }

    public static String total(Collection<Line> lines) {
        if (lines.isEmpty() || lines.stream().anyMatch(line -> line.cost() == null || line.quantity() == null)) return null;
        return lines.stream().map(line -> line.cost().multiply(BigDecimal.valueOf(line.quantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2).toPlainString();
    }

    public record Line(BigDecimal cost, Integer quantity) {}
}
