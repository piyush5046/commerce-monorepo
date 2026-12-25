package com.example.commerce.service;

import com.example.commerce.dto.ShipmentTrackingStatus;
import com.example.commerce.entity.NotificationOutboxEntry;
import com.example.commerce.entity.NotificationOutboxStatus;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentRefund;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.PriceDropAlertSubscription;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.PurchaseOrder;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.entity.StockAlertSubscription;
import com.example.commerce.entity.User;
import com.example.commerce.repository.NotificationOutboxRepository;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class NotificationOutboxService {

    private static final int MAX_ATTEMPTS = 5;
    private static final int BATCH_SIZE = 25;

    private final NotificationOutboxRepository repository;
    private final CarrierTrackingLinkService trackingLinks;

    public NotificationOutboxService(
        NotificationOutboxRepository repository,
        CarrierTrackingLinkService trackingLinks
    ) {
        this.repository = repository;
        this.trackingLinks = trackingLinks;
    }

    public void enqueuePaymentStatus(Payment payment) {
        Order order = payment.getOrder();
        String title = switch (payment.getStatus()) {
            case SUCCEEDED -> "Payment received";
            case FAILED -> "Payment failed";
            case REFUND_PENDING -> "Refund processing";
            case PARTIALLY_REFUNDED -> "Partial refund complete";
            case REFUNDED -> "Refund complete";
            case REFUND_FAILED -> "Refund failed";
            case PENDING -> null;
        };
        if (title == null) return;

        String body = title + " for order " + order.getOrderNumber() + ".\n"
            + "Amount: " + (order.getCurrency() == null ? "currency unknown" : order.getCurrency())
            + " " + payment.getAmount().toPlainString() + ".";
        enqueue(
            "payment:" + payment.getId() + ":" + payment.getStatus(),
            order,
            title + " - " + order.getOrderNumber(),
            body
        );
    }

    public void enqueuePaymentRefundStatus(PaymentRefund refund) {
        String title = switch (refund.getStatus()) {
            case PENDING -> "Refund processing";
            case SUCCEEDED -> "Refund complete";
            case FAILED -> "Refund failed";
        };
        Payment payment = refund.getPayment();
        Order order = payment.getOrder();
        String currency = order.getCurrency() == null ? "currency unknown" : order.getCurrency();
        enqueue(
            "payment-refund:" + refund.getId() + ":" + refund.getStatus(),
            order,
            title + " - " + order.getOrderNumber(),
            title + " for order " + order.getOrderNumber() + ".\n"
                + "Amount: " + currency + " " + refund.getAmount().toPlainString() + "."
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
                String trackingUrl = trackingLinks.url(order.getCarrier(), order.getTrackingNumber());
                if (trackingUrl != null) body += "\nTrack your shipment: " + trackingUrl;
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

    public void enqueueShipmentMilestone(
        Order order,
        ShipmentTrackingStatus status,
        String shipmentEventKey,
        Instant occurredAt,
        String location
    ) {
        String title;
        String details;
        switch (status) {
            case OUT_FOR_DELIVERY -> {
                if (order.getUser() != null && !order.getUser().isOutForDeliveryEmailEnabled()) return;
                title = "Out for delivery";
                details = "Your order " + order.getOrderNumber() + " is out for delivery.";
            }
            case DELIVERY_EXCEPTION -> {
                if (order.getUser() != null && !order.getUser().isDeliveryExceptionEmailEnabled()) return;
                title = "Delivery exception";
                details = "The carrier reported a delivery exception for order " + order.getOrderNumber() + ".";
            }
            default -> {
                return;
            }
        }
        String body = details + "\nCarrier: " + order.getCarrier()
            + "\nTracking number: " + order.getTrackingNumber()
            + "\nEvent time: " + occurredAt;
        if (location != null && !location.isBlank()) body += "\nLocation: " + location.trim();
        String trackingUrl = trackingLinks.url(order.getCarrier(), order.getTrackingNumber());
        if (trackingUrl != null) body += "\nTrack your shipment: " + trackingUrl;
        enqueue(
            "shipment-event:" + order.getId() + ":" + shipmentEventKey + ":email",
            order,
            title + " - " + order.getOrderNumber(),
            body
        );
    }

    public void enqueueShipmentExceptionResolution(Order order, String shipmentEventKey) {
        if (order.getUser() != null && !order.getUser().isDeliveryExceptionResolutionEmailEnabled()) return;

        String title = "Delivery exception resolved";
        String body = "The delivery exception for order " + order.getOrderNumber()
            + " has been reviewed and marked resolved.\n"
            + "This update does not confirm delivery. Check the carrier's tracking page for the latest status."
            + "\nCarrier: " + order.getCarrier()
            + "\nTracking number: " + order.getTrackingNumber() + ".";
        String trackingUrl = trackingLinks.url(order.getCarrier(), order.getTrackingNumber());
        if (trackingUrl != null) body += "\nTrack your shipment: " + trackingUrl;
        enqueue(
            "shipment-exception-resolution:" + order.getId() + ":" + shipmentEventKey + ":email",
            order,
            title + " - " + order.getOrderNumber(),
            body
        );
    }

    public void enqueueEstimatedDeliveryUpdate(Order order, Instant estimatedDeliveryAt) {
        if (order.getUser() != null && !order.getUser().isEstimatedDeliveryEmailEnabled()) return;

        String title = "Estimated delivery updated";
        String body = "The estimated delivery for order " + order.getOrderNumber()
            + " was updated to " + DateTimeFormatter.ISO_INSTANT.format(estimatedDeliveryAt) + "."
            + "\nCarrier: " + order.getCarrier()
            + "\nTracking number: " + order.getTrackingNumber() + ".";
        String trackingUrl = trackingLinks.url(order.getCarrier(), order.getTrackingNumber());
        if (trackingUrl != null) body += "\nTrack your shipment: " + trackingUrl;
        enqueue(
            "estimated-delivery:" + order.getId() + ":" + UUID.randomUUID(),
            order,
            title + " - " + order.getOrderNumber(),
            body
        );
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
                details = "Your return request was approved. Submit return tracking after shipping the item.";
            }
            case IN_TRANSIT -> {
                title = "Return shipment in transit";
                details = "Your return shipment is on its way to us.";
            }
            case RECEIVED -> {
                title = "Return received";
                details = "Your returned item has arrived and is awaiting inspection.";
            }
            case EXCHANGE_PENDING -> {
                title = "Exchange approved for shipment";
                details = "Your return passed inspection. The replacement variant is being prepared for shipment.";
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
        if ((status == ReturnStatus.APPROVED || status == ReturnStatus.IN_TRANSIT)
            && orderReturn.getReturnCarrier() != null
            && orderReturn.getReturnTrackingNumber() != null) {
            details += "\nReturn carrier: " + orderReturn.getReturnCarrier()
                + "\nReturn tracking number: " + orderReturn.getReturnTrackingNumber() + ".";
            String trackingUrl = trackingLinks.url(
                orderReturn.getReturnCarrier(), orderReturn.getReturnTrackingNumber()
            );
            if (trackingUrl != null) details += "\nTrack your return: " + trackingUrl;
        }
        enqueue(
            "return:" + orderReturn.getId() + ":" + status,
            order,
            title + " - " + order.getOrderNumber(),
            details + "\nOrder: " + order.getOrderNumber() + "."
        );
    }

    public void enqueueReturnExchangeShipped(OrderReturn orderReturn) {
        Order order = orderReturn.getOrder();
        String details = "Your replacement item for order " + order.getOrderNumber() + " has shipped."
            + "\nCarrier: " + orderReturn.getExchangeCarrier()
            + "\nTracking number: " + orderReturn.getExchangeTrackingNumber() + ".";
        String trackingUrl = trackingLinks.url(
            orderReturn.getExchangeCarrier(), orderReturn.getExchangeTrackingNumber()
        );
        if (trackingUrl != null) details += "\nTrack your replacement: " + trackingUrl;
        enqueue(
            "return:" + orderReturn.getId() + ":EXCHANGED",
            order,
            "Replacement shipped - " + order.getOrderNumber(),
            details
        );
    }

    public void enqueueReturnTrackingUpdate(OrderReturn orderReturn) {
        Order order = orderReturn.getOrder();
        String details = "Return shipment tracking is available for order " + order.getOrderNumber() + "."
            + "\nReturn carrier: " + orderReturn.getReturnCarrier()
            + "\nReturn tracking number: " + orderReturn.getReturnTrackingNumber() + ".";
        String trackingUrl = trackingLinks.url(
            orderReturn.getReturnCarrier(), orderReturn.getReturnTrackingNumber()
        );
        if (trackingUrl != null) details += "\nTrack your return: " + trackingUrl;
        enqueue(
            "return:" + orderReturn.getId() + ":tracking:" + UUID.randomUUID(),
            order,
            "Return shipment tracking - " + order.getOrderNumber(),
            details
        );
    }

    public void enqueueReturnReceived(OrderReturn orderReturn) {
        Order order = orderReturn.getOrder();
        enqueue(
            "return:" + orderReturn.getId() + ":RECEIVED",
            order,
            "Return received - " + order.getOrderNumber(),
            "Your returned item for order " + order.getOrderNumber()
                + " has arrived and is awaiting inspection. Your refund status will update after inspection."
        );
    }

    public boolean enqueueReturnSlaAlert(
        OrderReturn orderReturn,
        Long adminId,
        String recipientEmail,
        Instant dueAt,
        boolean followUp
    ) {
        Order order = orderReturn.getOrder();
        String phase = followUp ? "FOLLOWUP" : "OVERDUE";
        String subject = (followUp ? "Return still overdue: " : "Return SLA overdue: ")
            + order.getOrderNumber();
        String body = "Return #" + orderReturn.getId() + " for order " + order.getOrderNumber()
            + (followUp ? " remains" : " is") + " overdue in status " + orderReturn.getStatus() + ".\n"
            + "SLA deadline: " + DateTimeFormatter.ISO_INSTANT.format(dueAt) + ".\n"
            + "Review this return in the admin returns queue.";
        String eventKey = "return-sla:" + orderReturn.getId() + ":" + orderReturn.getStatus()
            + ":" + adminId + ":" + phase;
        return enqueue(eventKey, recipientEmail, subject, body);
    }

    public void enqueueBackInStock(StockAlertSubscription subscription) {
        Product product = subscription.getProduct();
        Product family = product.getParentProduct() == null ? product : product.getParentProduct();
        String eventKey = "stock-alert:" + subscription.getId() + ":"
            + subscription.getNotificationGeneration();
        String title = family.getName() + " is back in stock";
        String details = family.getName() + " is back in stock.";
        if (product.getParentProduct() != null) {
            String option = Stream.of(
                product.getVariantSize() == null ? null : "Size: " + product.getVariantSize(),
                product.getVariantColor() == null ? null : "Color: " + product.getVariantColor()
            ).filter(Objects::nonNull).collect(Collectors.joining(", "));
            title = "Selected option of " + family.getName() + " is back in stock";
            details = "The selected option of " + family.getName() + " (" + option + ") is back in stock.";
        }
        enqueue(
            eventKey,
            subscription.getUser().getEmail(),
            title,
            details + " Visit the product page to see available options and prices."
        );
    }

    public void enqueueLowStockAlert(Product product, User admin) {
        Product family = product.getParentProduct() == null ? product : product.getParentProduct();
        String option = Stream.of(
            product.getVariantSize() == null ? null : "Size: " + product.getVariantSize(),
            product.getVariantColor() == null ? null : "Color: " + product.getVariantColor()
        ).filter(Objects::nonNull).collect(Collectors.joining(", "));
        String body = family.getName() + " (SKU: " + product.getSku() + ") reached its reorder point.\n"
            + (option.isEmpty() ? "" : option + "\n")
            + "Stock at alert: " + product.getStockQuantity() + "\n"
            + "Reorder point: " + product.getReorderPoint() + "\n"
            + "Review current stock in the admin inventory replenishment queue.";
        enqueue("low-stock:" + product.getId() + ":" + product.getLowStockAlertGeneration() + ":" + admin.getId(),
            admin.getEmail(), "Low stock: " + product.getSku(), body);
    }

    public boolean enqueuePurchaseOrderOverdueAlert(PurchaseOrder order, User admin, String frontendBaseUrl) {
        String key = "purchase-overdue:" + order.getId() + ":" + order.getArrivalDateGeneration() + ":" + admin.getId();
        String body = "Purchase order #" + order.getId() + " from " + order.getSupplier()
            + " is still outstanding. Its expected arrival date was " + order.getExpectedArrivalDate() + " (UTC).\n"
            + "Review the order: " + frontendBaseUrl.replaceAll("/+$", "")
            + "/admin/purchase-orders?orderId=" + order.getId();
        return enqueue(key, admin.getEmail(), "Overdue purchase order #" + order.getId(), body);
    }

    public boolean enqueuePurchaseOrderFollowUpAlert(PurchaseOrder order, User admin, String frontendBaseUrl) {
        String key = "purchase-follow-up:" + order.getId() + ":" + order.getFollowUpDateGeneration() + ":" + admin.getId();
        String body = "A supplier follow-up for purchase order #" + order.getId() + " from " + order.getSupplier()
            + " is due on " + order.getNextFollowUpDate() + " (UTC).\n"
            + "Review the order: " + frontendBaseUrl.replaceAll("/+$", "")
            + "/admin/purchase-orders?orderId=" + order.getId()
            + "\nThis internal reminder does not contact the supplier.";
        return enqueue(key, admin.getEmail(), "Purchase order follow-up due #" + order.getId(), body);
    }

    public void enqueuePriceDropAlert(
        PriceDropAlertSubscription subscription,
        BigDecimal previousPrice,
        BigDecimal currentPrice,
        String currency
    ) {
        Product product = subscription.getProduct();
        Product family = product.getParentProduct() == null ? product : product.getParentProduct();
        String title = product.getParentProduct() == null
            ? product.getName() + " price dropped"
            : family.getName() + " option price dropped";
        String priceDetails;
        if (product.getParentProduct() == null) {
            priceDetails = "The default price for " + product.getName();
        } else {
            String option = Stream.of(
                product.getVariantSize() == null ? null : "Size: " + product.getVariantSize(),
                product.getVariantColor() == null ? null : "Color: " + product.getVariantColor()
            ).filter(Objects::nonNull).collect(Collectors.joining(", "));
            priceDetails = "The price for " + family.getName() + " (" + option + ")";
        }
        enqueue(
            "price-drop:" + subscription.getId() + ":" + subscription.getNotificationGeneration(),
            subscription.getUser().getEmail(),
            title,
            priceDetails + " dropped from " + currency + " "
                + previousPrice.toPlainString() + " to " + currency + " " + currentPrice.toPlainString()
                + ". Visit the product page to review the current price and available options."
        );
    }

    public void enqueueAccountMessage(String eventKey, String recipientEmail, String subject, String body) {
        enqueue(eventKey, recipientEmail, subject, body);
    }

    public int cancelPendingCartReminders(Long userId) {
        return repository.cancelPendingCartReminders(
            "cart-reminder:" + userId + ":",
            NotificationOutboxStatus.PENDING,
            NotificationOutboxStatus.CANCELLED
        );
    }

    public boolean cancelClaimedCartReminder(NotificationOutboxEntry claim) {
        return repository.cancelClaimedCartReminder(
            claim.getId(),
            NotificationOutboxStatus.PROCESSING,
            NotificationOutboxStatus.CANCELLED,
            claim.getLeaseExpiresAt(),
            claim.getRetryGeneration()
        ) == 1;
    }

    public boolean cancelClaimedEventReminder(NotificationOutboxEntry claim) {
        return repository.cancelClaimedEventReminder(
            claim.getId(),
            NotificationOutboxStatus.PROCESSING,
            NotificationOutboxStatus.CANCELLED,
            claim.getLeaseExpiresAt(),
            claim.getRetryGeneration()
        ) == 1;
    }

    public int cancelPendingPurchaseOrderAlerts(Long orderId) {
        return repository.cancelPendingPurchaseOrderAlerts("purchase-overdue:" + orderId + ":",
            NotificationOutboxStatus.PENDING, NotificationOutboxStatus.FAILED, NotificationOutboxStatus.CANCELLED);
    }

    public int cancelPendingPurchaseOrderFollowUpAlerts(Long orderId) {
        return repository.cancelPendingPurchaseOrderAlerts("purchase-follow-up:" + orderId + ":",
            NotificationOutboxStatus.PENDING, NotificationOutboxStatus.FAILED, NotificationOutboxStatus.CANCELLED);
    }

    public boolean cancelClaimedPurchaseOrderAlert(NotificationOutboxEntry claim) {
        return repository.cancelClaimedPurchaseOrderAlert(claim.getId(), NotificationOutboxStatus.PROCESSING,
            NotificationOutboxStatus.CANCELLED, claim.getLeaseExpiresAt(), claim.getRetryGeneration()) == 1;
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

    public boolean markSent(NotificationOutboxEntry claim, Instant sentAt) {
        return repository.markSent(
            claim.getId(),
            NotificationOutboxStatus.PROCESSING,
            NotificationOutboxStatus.SENT,
            sentAt,
            claim.getLeaseExpiresAt(),
            claim.getRetryGeneration()
        ) == 1;
    }

    public boolean recordFailure(NotificationOutboxEntry claim, String errorType, Instant failedAt) {
        boolean failed = claim.getAttempts() >= MAX_ATTEMPTS;
        long retryDelaySeconds = Math.min(3600, 30L << Math.min(claim.getAttempts() - 1, 7));
        return repository.recordFailure(claim.getId(), NotificationOutboxStatus.PROCESSING,
            failed ? NotificationOutboxStatus.FAILED : NotificationOutboxStatus.PENDING, errorType,
            failed ? failedAt : failedAt.plus(retryDelaySeconds, ChronoUnit.SECONDS),
            claim.getLeaseExpiresAt(), claim.getRetryGeneration()) == 1;
    }

    private boolean enqueue(String eventKey, Order order, String subject, String body) {
        return enqueue(
            eventKey,
            order.getUser() == null ? order.getGuestEmail() : order.getUser().getEmail(),
            subject,
            body
        );
    }

    private boolean enqueue(String eventKey, String recipientEmail, String subject, String body) {
        if (repository.existsByEventKey(eventKey)) return false;

        NotificationOutboxEntry entry = new NotificationOutboxEntry();
        entry.setEventKey(eventKey);
        entry.setRecipientEmail(recipientEmail);
        entry.setSubject(subject);
        entry.setBodyText(body);
        repository.save(entry);
        return true;
    }
}
