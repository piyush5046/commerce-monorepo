package com.example.commerce.service;

import com.example.commerce.config.StoreCurrency;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.repository.SalesAnalyticsRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SalesAnalyticsService {
    private static final List<PaymentStatus> RETAINED_STATUSES = List.of(
        PaymentStatus.SUCCEEDED, PaymentStatus.REFUND_PENDING, PaymentStatus.REFUND_FAILED,
        PaymentStatus.PARTIALLY_REFUNDED);
    private final SalesAnalyticsRepository repository;
    private final StoreCurrency storeCurrency;

    public SalesAnalyticsService(SalesAnalyticsRepository repository, StoreCurrency storeCurrency) {
        this.repository = repository;
        this.storeCurrency = storeCurrency;
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(LocalDate from, LocalDate to) {
        CurrencyDashboard grouped = byCurrency(from, to);
        if (grouped.groups().size() > 1
            || (!grouped.groups().isEmpty() && grouped.groups().getFirst().currency() == null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Sales contain multiple or unknown currencies. Use /api/admin/sales/currencies.");
        }
        CurrencyGroup group = grouped.groups().isEmpty()
            ? new CurrencyGroup(storeCurrency.current(), 0, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO,
                BigDecimal.ZERO, 0, 0, List.of())
            : grouped.groups().getFirst();
        return new Dashboard(from, to, group.currency(), grouped.orderCount(), group.paidOrders(),
            group.grossPaid(), group.refundedOrders(), group.refundedAmount(), group.netPaid(),
            group.pendingRefundOrders(), group.failedRefundOrders(), grouped.orderStatuses(), group.topProducts());
    }

    @Transactional(readOnly = true)
    public CurrencyDashboard byCurrency(LocalDate from, LocalDate to) {
        var start = from.atStartOfDay(ZoneOffset.UTC).toInstant();
        var end = to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Map<OrderStatus, Long> statuses = new EnumMap<>(OrderStatus.class);
        for (OrderStatus status : OrderStatus.values()) statuses.put(status, 0L);
        Map<String, Totals> groups = new TreeMap<>();
        long orderCount = 0;
        for (var row : repository.orderTotals(start, end)) {
            long count = row.getOrderCount();
            statuses.merge(row.getOrderStatus(), count, Long::sum);
            orderCount += count;
            Totals total = groups.computeIfAbsent(row.getCurrency() == null ? "" : row.getCurrency(), key -> new Totals());
            total.orders += count;
            PaymentStatus payment = row.getPaymentStatus();
            if (payment != null && (payment == PaymentStatus.REFUNDED || RETAINED_STATUSES.contains(payment))) {
                total.paid += count;
                total.gross = total.gross.add(row.getTotalAmount());
                if (payment == PaymentStatus.REFUNDED || payment == PaymentStatus.PARTIALLY_REFUNDED) {
                    total.refunded += count;
                    total.refunds = total.refunds.add(payment == PaymentStatus.REFUNDED
                        ? row.getTotalAmount()
                        : row.getRefundAmount());
                } else if (payment == PaymentStatus.REFUND_PENDING) {
                    total.pending += count;
                } else if (payment == PaymentStatus.REFUND_FAILED) {
                    total.failed += count;
                }
            }
        }
        List<CurrencyGroup> results = new ArrayList<>();
        for (var entry : groups.entrySet()) {
            String code = entry.getKey().isEmpty() ? null : entry.getKey();
            Totals total = entry.getValue();
            List<Product> products = repository.topProducts(start, end, RETAINED_STATUSES, code,
                ReturnStatus.REFUNDED, PageRequest.of(0, 10))
                .stream().map(row -> new Product(row.getSku(), row.getName(), row.getUnits(),
                    code == null ? null : row.getMerchandiseAmount())).toList();
            results.add(new CurrencyGroup(code, total.orders, total.paid,
                code == null ? null : total.gross, total.refunded,
                code == null ? null : total.refunds, code == null ? null : total.gross.subtract(total.refunds),
                total.pending, total.failed, products));
        }
        return new CurrencyDashboard(from, to, orderCount, statuses, results);
    }

    private static class Totals {
        long orders, paid, refunded, pending, failed;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal refunds = BigDecimal.ZERO;
    }

    public record Product(String sku, String name, long units, BigDecimal merchandiseAmount) {}
    public record CurrencyGroup(String currency, long orderCount, long paidOrders, BigDecimal grossPaid,
        long refundedOrders, BigDecimal refundedAmount, BigDecimal netPaid, long pendingRefundOrders,
        long failedRefundOrders, List<Product> topProducts) {}
    public record CurrencyDashboard(LocalDate from, LocalDate to, long orderCount,
        Map<OrderStatus, Long> orderStatuses, List<CurrencyGroup> groups) {}
    public record Dashboard(LocalDate from, LocalDate to, String currency, long orderCount, long paidOrders,
        BigDecimal grossPaid, long refundedOrders, BigDecimal refundedAmount, BigDecimal netPaid,
        long pendingRefundOrders, long failedRefundOrders, Map<OrderStatus, Long> orderStatuses,
        List<Product> topProducts) {}
}
