package com.example.commerce.service;

import com.example.commerce.dto.OrderSearchFilter;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderSearchSpecification;
import com.example.commerce.repository.PaymentRepository;
import jakarta.persistence.EntityManager;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderCsvExportService {
    private static final int BATCH_SIZE = 200;
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final EntityManager entityManager;

    public OrderCsvExportService(OrderRepository orders, PaymentRepository payments, EntityManager entityManager) {
        this.orders = orders;
        this.payments = payments;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void write(OrderSearchFilter filter, OutputStream output) throws IOException {
        var writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write("\ufefforder_number,created_at_utc,order_status,payment_status,currency,subtotal,discount,shipping,tax,original_total\r\n");
        int pageNumber = 0;
        Page<Order> page;
        do {
            page = orders.findAll(
                OrderSearchSpecification.matching(null, filter.query(), filter.status(), filter.paymentStatus(),
                    filter.noPayment(), filter.from(), filter.before()),
                PageRequest.of(pageNumber++, BATCH_SIZE,
                    Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
            if (!page.isEmpty()) {
                var ids = page.getContent().stream().map(Order::getId).toList();
                Map<Long, PaymentStatus> statuses = payments.findLatestByOrderIds(ids).stream()
                    .collect(Collectors.toMap(p -> p.getOrder().getId(), p -> p.getStatus()));
                for (Order order : page) {
                    PaymentStatus payment = statuses.get(order.getId());
                    writer.write(text(order.getOrderNumber()) + "," + text(order.getCreatedAt().toString()) + ","
                        + text(order.getStatus().name()) + "," + text(payment == null ? "NOT_PAID" : payment.name()) + ","
                        + text(order.getCurrency() == null ? "UNKNOWN" : order.getCurrency()) + ","
                        + number(order.getSubtotalAmount()) + "," + number(order.getDiscountAmount()) + ","
                        + number(order.getShippingAmount()) + "," + number(order.getTaxAmount()) + ","
                        + number(order.getTotalAmount()) + "\r\n");
                }
            }
            writer.flush();
            entityManager.clear();
        } while (page.hasNext());
    }

    static String text(String value) {
        if (value == null) value = "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC);
        int offset = 0;
        boolean leadingControl = false;
        while (offset < normalized.length()) {
            int codePoint = normalized.codePointAt(offset);
            if (!Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint)
                && !Character.isISOControl(codePoint) && Character.getType(codePoint) != Character.FORMAT) break;
            leadingControl |= Character.isISOControl(codePoint);
            offset += Character.charCount(codePoint);
        }
        boolean formula = offset < normalized.length() && "=+-@".indexOf(normalized.codePointAt(offset)) >= 0;
        return "\"" + (leadingControl || formula ? "'" : "") + value.replace("\"", "\"\"") + "\"";
    }

    private static String number(BigDecimal value) {
        return value.toPlainString();
    }
}
