package com.example.commerce.service;

import com.example.commerce.entity.NotificationOutboxEntry;
import com.example.commerce.entity.NotificationOutboxStatus;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.StockAlertSubscription;
import com.example.commerce.repository.NotificationOutboxRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class NotificationOutboxService {

    private static final int MAX_ATTEMPTS = 5;
    private static final int BATCH_SIZE = 25;

    private final NotificationOutboxRepository repository;
    private final String currency;

    public NotificationOutboxService(
        NotificationOutboxRepository repository,
        @Value("${app.stripe.currency:usd}") String currency
    ) {
        this.repository = repository;
        this.currency = currency.toUpperCase(Locale.ROOT);
    }

    public void enqueuePaymentStatus(Payment payment) {
        Order order = payment.getOrder();
        String title = switch (payment.getStatus()) {
            case SUCCEEDED -> "Payment received";
            case FAILED -> "Payment failed";
            case REFUND_PENDING -> "Refund processing";
            case REFUNDED -> "Refund complete";
            case REFUND_FAILED -> "Refund failed";
            case PENDING -> null;
        };
        if (title == null) return;

        String body = title + " for order " + order.getOrderNumber() + ".\n"
            + "Amount: " + currency + " " + payment.getAmount().toPlainString() + ".";
        enqueue(
            "payment:" + payment.getId() + ":" + payment.getStatus(),
            order,
            title + " - " + order.getOrderNumber(),
            body
        );
    }

    public void enqueueOrderStatus(Order order, OrderStatus status) {
        String title;
        String body;
        switch (status) {
            case SHIPPED -> {
                title = "Order shipped";
                body = "Order " + order.getOrderNumber() + " has shipped.\n"
                    + "Carrier: " + order.getCarrier() + "\n"
                    + "Tracking number: " + order.getTrackingNumber() + ".";
            }
            case DELIVERED -> {
                title = "Order delivered";
                body = "Order " + order.getOrderNumber() + " was marked delivered.";
            }
            case CANCELLED -> {
                title = "Order cancelled";
                body = "Order " + order.getOrderNumber() + " has been cancelled.";
            }
            default -> {
                return;
            }
        }
        enqueue("order:" + order.getId() + ":" + status, order, title + " - " + order.getOrderNumber(), body);
    }

    public void enqueueReturnStatus(OrderReturn orderReturn) {
        ReturnStatus status = orderReturn.getStatus();
        String title;
        String details;
        switch (status) {
            case REQUESTED -> {
                title = "Return request received";
                details = "We received your return request.";
            }
            case APPROVED -> {
                title = "Return request approved";
                details = "Your return request was approved. A refund will be requested after receipt and inspection.";
            }
            case REJECTED -> {
                title = "Return request not approved";
                details = "Your return request was not approved.";
                if (orderReturn.getAdminNote() != null && !orderReturn.getAdminNote().isBlank()) {
                    details += "\nNote: " + orderReturn.getAdminNote();
                }
            }
            default -> {
                return;
            }
        }
        Order order = orderReturn.getOrder();
        enqueue(
            "return:" + orderReturn.getId() + ":" + status,
            order,
            title + " - " + order.getOrderNumber(),
            details + "\nOrder: " + order.getOrderNumber() + "."
        );
    }

    public void enqueueBackInStock(StockAlertSubscription subscription) {
        Product product = subscription.getProduct();
        String eventKey = "stock-alert:" + subscription.getId() + ":"
            + subscription.getNotificationGeneration();
        enqueue(
            eventKey,
            subscription.getUser().getEmail(),
            product.getName() + " is back in stock",
            product.getName() + " (" + product.getSku() + ") is back in stock.\n"
                + "Price: " + currency + " " + product.getPrice().toPlainString() + "."
        );
    }

    @Transactional(readOnly = true)
    public List<Long> findDueIds(Instant now) {
        return repository.findDueIds(
            NotificationOutboxStatus.PENDING,
            NotificationOutboxStatus.PROCESSING,
            now,
            PageRequest.of(0, BATCH_SIZE)
        );
    }

    public void failExpiredClaims(Instant now) {
        repository.failExpiredClaims(
            NotificationOutboxStatus.PROCESSING,
            NotificationOutboxStatus.FAILED,
            now,
            MAX_ATTEMPTS,
            "Maximum attempts exceeded after worker lease expired"
        );
    }

    public Optional<NotificationOutboxEntry> claim(Long id, Instant now, Instant leaseExpiresAt) {
        int updated = repository.claimIfAvailable(
            id,
            NotificationOutboxStatus.PENDING,
            NotificationOutboxStatus.PROCESSING,
            now,
            leaseExpiresAt,
            MAX_ATTEMPTS
        );
        if (updated == 0) return Optional.empty();
        return repository.findById(id);
    }

    public boolean markSent(Long id, Instant sentAt) {
        return repository.markSent(
            id,
            NotificationOutboxStatus.PROCESSING,
            NotificationOutboxStatus.SENT,
            sentAt
        ) == 1;
    }

    public void recordFailure(Long id, String errorType, Instant failedAt) {
        NotificationOutboxEntry entry = repository.findById(id)
            .orElseThrow(() -> new IllegalStateException("Notification outbox entry not found: " + id));
        if (entry.getStatus() != NotificationOutboxStatus.PROCESSING) return;

        entry.setLastError(errorType);
        entry.setLeaseExpiresAt(null);
        if (entry.getAttempts() >= MAX_ATTEMPTS) {
            entry.setStatus(NotificationOutboxStatus.FAILED);
        } else {
            long retryDelaySeconds = Math.min(3600, 30L << Math.min(entry.getAttempts() - 1, 7));
            entry.setStatus(NotificationOutboxStatus.PENDING);
            entry.setNextAttemptAt(failedAt.plus(retryDelaySeconds, ChronoUnit.SECONDS));
        }
        repository.save(entry);
    }

    private void enqueue(String eventKey, Order order, String subject, String body) {
        enqueue(eventKey, order.getUser().getEmail(), subject, body);
    }

    private void enqueue(String eventKey, String recipientEmail, String subject, String body) {
        if (repository.existsByEventKey(eventKey)) return;

        NotificationOutboxEntry entry = new NotificationOutboxEntry();
        entry.setEventKey(eventKey);
        entry.setRecipientEmail(recipientEmail);
        entry.setSubject(subject);
        entry.setBodyText(body);
        repository.save(entry);
    }
}
