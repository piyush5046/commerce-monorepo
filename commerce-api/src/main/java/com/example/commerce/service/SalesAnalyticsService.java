package com.example.commerce.service;

import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.repository.SalesAnalyticsRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SalesAnalyticsService {
    private static final List<PaymentStatus> RETAINED_STATUSES = List.of(
        PaymentStatus.SUCCEEDED, PaymentStatus.REFUND_PENDING, PaymentStatus.REFUND_FAILED);
    private final SalesAnalyticsRepository repository;
    private final String currency;

    public SalesAnalyticsService(SalesAnalyticsRepository repository,
        @Value("${app.stripe.currency:usd}") String currency) {
        this.repository = repository;
        this.currency = currency.toUpperCase(Locale.ROOT);
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(LocalDate from, LocalDate to) {
        var start = from.atStartOfDay(ZoneOffset.UTC).toInstant();
        var end = to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Map<OrderStatus, Long> statuses = new EnumMap<>(OrderStatus.class);
        for (OrderStatus status : OrderStatus.values()) statuses.put(status, 0L);
        long orderCount = 0;
        long paidOrders = 0;
        long refundedOrders = 0;
        long pendingRefundOrders = 0;
        long failedRefundOrders = 0;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal refunds = BigDecimal.ZERO;
        for (var row : repository.orderTotals(start, end)) {
            long count = row.getOrderCount();
            statuses.merge(row.getOrderStatus(), count, Long::sum);
            orderCount += count;
            PaymentStatus payment = row.getPaymentStatus();
            if (payment != null && (payment == PaymentStatus.REFUNDED || RETAINED_STATUSES.contains(payment))) {
                paidOrders += count;
                gross = gross.add(row.getTotalAmount());
                if (payment == PaymentStatus.REFUNDED) {
                    refundedOrders += count;
                    refunds = refunds.add(row.getTotalAmount());
                } else if (payment == PaymentStatus.REFUND_PENDING) {
                    pendingRefundOrders += count;
                } else if (payment == PaymentStatus.REFUND_FAILED) {
                    failedRefundOrders += count;
                }
            }
        }
        List<Product> products = repository.topProducts(start, end, RETAINED_STATUSES, PageRequest.of(0, 10))
            .stream().map(row -> new Product(row.getSku(), row.getName(), row.getUnits(),
                row.getMerchandiseAmount())).toList();
        return new Dashboard(from, to, currency, orderCount, paidOrders, gross, refundedOrders, refunds,
            gross.subtract(refunds), pendingRefundOrders, failedRefundOrders, statuses, products);
    }

    public record Product(String sku, String name, long units, BigDecimal merchandiseAmount) {}
    public record Dashboard(LocalDate from, LocalDate to, String currency, long orderCount, long paidOrders,
        BigDecimal grossPaid, long refundedOrders, BigDecimal refundedAmount, BigDecimal netPaid,
        long pendingRefundOrders, long failedRefundOrders, Map<OrderStatus, Long> orderStatuses,
        List<Product> topProducts) {}
}
