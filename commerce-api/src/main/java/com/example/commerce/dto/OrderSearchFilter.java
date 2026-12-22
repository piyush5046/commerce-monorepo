package com.example.commerce.dto;

import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record OrderSearchFilter(String query, OrderStatus status, PaymentStatus paymentStatus,
    boolean noPayment, Instant from, Instant before) {

    public static OrderSearchFilter parse(String query, String status, String paymentStatus, String from, String to) {
        if (query.length() > 40) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order search or page");
        }
        OrderStatus orderStatus = parseStatus(status, OrderStatus.class);
        boolean noPayment = "NOT_PAID".equals(paymentStatus);
        PaymentStatus payment = noPayment ? null : parseStatus(paymentStatus, PaymentStatus.class);
        LocalDate start = parseDate(from);
        LocalDate end = parseDate(to);
        if (start != null && end != null && start.isAfter(end)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order date range");
        }
        return new OrderSearchFilter(query.trim(), orderStatus, payment, noPayment,
            start == null ? null : start.atStartOfDay(ZoneOffset.UTC).toInstant(),
            end == null ? null : end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    private static <T extends Enum<T>> T parseStatus(String value, Class<T> type) {
        if (value.isEmpty()) return null;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order or payment status");
        }
    }

    private static LocalDate parseDate(String value) {
        if (value.isEmpty()) return null;
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dates must use YYYY-MM-DD");
        }
        try {
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() < 1 || date.getYear() > 9998) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order date");
            }
            return date;
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order date");
        }
    }
}
