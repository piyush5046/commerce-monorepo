package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.commerce.service.ShippingRateService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ShippingRateServiceTest {

    @Test
    void shouldPreferRegionThenCountryThenDefaultRates() {
        ShippingRateService service = new ShippingRateService(
            new BigDecimal("8.50"),
            "US=5.00,US-CA=4.25",
            "",
            ""
        );

        assertThat(service.calculate("us", "ca", new BigDecimal("20.00")))
            .isEqualByComparingTo("4.25");
        assertThat(service.calculate("US", "NY", new BigDecimal("20.00")))
            .isEqualByComparingTo("5.00");
        assertThat(service.calculate("CA", "ON", new BigDecimal("20.00")))
            .isEqualByComparingTo("8.50");
    }

    @Test
    void shouldApplyFreeShippingThresholdToDiscountedSubtotal() {
        ShippingRateService service = new ShippingRateService(
            new BigDecimal("8.50"),
            "US-CA=4.25",
            "100.00",
            ""
        );

        assertThat(service.calculate("US", "CA", new BigDecimal("99.99")))
            .isEqualByComparingTo("4.25");
        assertThat(service.calculate("US", "CA", new BigDecimal("100.00")))
            .isEqualByComparingTo("0.00");
    }

    @Test
    void shouldRejectNegativeOrMalformedRates() {
        assertThatThrownBy(() -> new ShippingRateService(
            new BigDecimal("-1.00"),
            "",
            "",
            ""
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new ShippingRateService(
            BigDecimal.ZERO,
            "US-CA=four",
            "",
            ""
        )).isInstanceOf(NumberFormatException.class);
    }

    @Test
    void shouldApplyOptionSpecificRatesAndOnlyDiscountStandardShipping() {
        ShippingRateService service = new ShippingRateService(
            new BigDecimal("8.50"),
            "US=5.00,US:EXPRESS=12.00,US-CA:EXPRESS=9.00",
            "100.00",
            "15.00"
        );

        assertThat(service.calculate("US", "CA", new BigDecimal("100.00"), "STANDARD"))
            .isEqualByComparingTo("0.00");
        assertThat(service.calculate("US", "CA", new BigDecimal("100.00"), "EXPRESS"))
            .isEqualByComparingTo("9.00");
        assertThat(service.calculate("US", "NY", new BigDecimal("10.00"), "EXPRESS"))
            .isEqualByComparingTo("12.00");
        assertThat(service.calculate("CA", "ON", new BigDecimal("10.00"), "EXPRESS"))
            .isEqualByComparingTo("15.00");
    }
}