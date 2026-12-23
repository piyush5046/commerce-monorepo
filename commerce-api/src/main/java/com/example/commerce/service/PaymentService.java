package com.example.commerce.service;

import com.example.commerce.dto.PaymentResponseDTO;
import com.example.commerce.config.StoreCurrency;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderReturnRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

@Service
@Transactional(readOnly = true)
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final OrderReturnRepository returnRepository;
    private final UserRepository userRepository;
    private final PaymentProvider paymentProvider;
    private final StripeWebhookService stripeWebhookService;
    private final OrderCancellationFinalizer cancellationFinalizer;
    private final NotificationOutboxService notificationOutboxService;
    private final EntityManager entityManager;
    private final OrderActivityService activity;
    private final String returnBaseUrl;

    public PaymentService(
        PaymentRepository paymentRepository,
        OrderRepository orderRepository,
        OrderReturnRepository returnRepository,
        UserRepository userRepository,
        PaymentProvider paymentProvider,
        StripeWebhookService stripeWebhookService,
        OrderCancellationFinalizer cancellationFinalizer,
        NotificationOutboxService notificationOutboxService,
        EntityManager entityManager,
        OrderActivityService activity,
        @Value("${app.payment.return-base-url:http://localhost:4200}") String returnBaseUrl
    ) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.returnRepository = returnRepository;
        this.userRepository = userRepository;
        this.paymentProvider = paymentProvider;
        this.stripeWebhookService = stripeWebhookService;
        this.cancellationFinalizer = cancellationFinalizer;
        this.notificationOutboxService = notificationOutboxService;
        this.entityManager = entityManager;
        this.activity = activity;
        this.returnBaseUrl = returnBaseUrl;
    }

    @Transactional
    public PaymentResponseDTO payOrder(
        Long orderId,
        String idempotencyKey,
        String paymentMethod,
        Authentication auth,
        String guestAccessToken
    ) {

        String key = idempotencyKey == null || idempotencyKey.isBlank()
            ? UUID.randomUUID().toString()
            : idempotencyKey.trim();

        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        authorizeOrder(order, auth, guestAccessToken);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new InvalidOrderStatusException("Cannot pay for a cancelled order.");
        }
        String currency = StoreCurrency.required(order);

        var replay = paymentRepository.findByIdempotencyKey(key);
        if (replay.isPresent()) {
            authorizeOrder(replay.get().getOrder(), auth, guestAccessToken);
            if (!replay.get().getOrder().getId().equals(orderId)) {
                throw new IllegalArgumentException("Idempotency key was already used for another order");
            }
            if (!replay.get().getPaymentMethod().equalsIgnoreCase(paymentMethod)) {
                throw new IllegalArgumentException("Idempotency key was already used with a different payment method");
            }
            return toResponse(replay.get());
        }

        var existing = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId);
        if (existing.isPresent()
            && (existing.get().getStatus() == PaymentStatus.REFUND_PENDING
                || existing.get().getStatus() == PaymentStatus.PARTIALLY_REFUNDED
                || existing.get().getStatus() == PaymentStatus.REFUNDED
                || existing.get().getStatus() == PaymentStatus.REFUND_FAILED)) {
            throw new InvalidOrderStatusException("This payment is being refunded or has already been refunded.");
        }
        if (existing.isPresent() && existing.get().getStatus() == PaymentStatus.SUCCEEDED) {
            return toResponse(existing.get());
        }
        if (existing.isPresent() && existing.get().getStatus() == PaymentStatus.PENDING) {
            return toResponse(existing.get());
        }

        var result = paymentProvider.createCheckoutSession(new PaymentProvider.CheckoutRequest(
            order.getId(),
            order.getOrderNumber(),
            order.getTotalAmount(),
            currency.toLowerCase(java.util.Locale.ROOT),
            paymentMethod,
            key,
            returnUrl("success", order.getId()),
            returnUrl("cancelled", order.getId())
        ));

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setPaymentMethod(paymentMethod);
        payment.setIdempotencyKey(key);
        payment.setProviderReference(result.providerReference());
        payment.setCheckoutUrl(result.checkoutUrl());
        payment.setStatus(result.status());

        Payment savedPayment = paymentRepository.save(payment);
        activity.record(order, "PAYMENT", savedPayment.getStatus().name(), InventoryMovementService.actor(auth));
        notificationOutboxService.enqueuePaymentStatus(savedPayment);
        return toResponse(savedPayment);
    }

    @Transactional(readOnly = true)
    public PaymentResponseDTO getPayment(Long orderId, Authentication auth, String guestAccessToken) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        authorizeOrder(order, auth, guestAccessToken);
        StoreCurrency.required(order);

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Payment not found for order id: " + orderId));
        return toResponse(payment);
    }

    @Transactional
    public void handleStripeWebhook(String payload, String signature) {
        StripeWebhookService.VerifiedPaymentEvent event = stripeWebhookService.verify(payload, signature);
        if (event.refundEvent()) {
            handleRefundWebhook(event);
            return;
        }
        if (event.status() == null) return;

        Payment payment = paymentRepository.findByProviderReference(event.sessionId())
            .orElseThrow(() -> new ResourceNotFoundException(
                "Payment not found for Stripe Checkout Session: " + event.sessionId()
            ));
        orderRepository.findByIdForUpdate(payment.getOrder().getId())
            .orElseThrow(() -> new ResourceNotFoundException("Order not found for Stripe Checkout Session."));
        entityManager.refresh(payment, LockModeType.PESSIMISTIC_WRITE);

        long expectedAmountMinor = payment.getAmount().movePointRight(2).longValueExact();
        if (!"STRIPE".equalsIgnoreCase(payment.getPaymentMethod())
            || !payment.getOrder().getId().equals(event.orderId())
            || event.amountMinor() == null
            || expectedAmountMinor != event.amountMinor()
            || payment.getOrder().getCurrency() == null
            || !payment.getOrder().getCurrency().equalsIgnoreCase(event.currency())) {
            throw new InvalidPaymentWebhookException("Stripe webhook does not match the stored payment.");
        }

        if (payment.getStatus() == PaymentStatus.PENDING) {
            payment.setStatus(event.status());
            if (event.paymentIntentReference() != null && !event.paymentIntentReference().isBlank()) {
                payment.setPaymentIntentReference(event.paymentIntentReference());
            }
            paymentRepository.save(payment);
            activity.record(payment.getOrder(), "PAYMENT", event.status().name(), null);
            notificationOutboxService.enqueuePaymentStatus(payment);
            if (event.status() == PaymentStatus.FAILED
                && (payment.getOrder().getStatus() == OrderStatus.PENDING
                    || payment.getOrder().getStatus() == OrderStatus.CONFIRMED)) {
                cancellationFinalizer.cancelAndRestoreStock(payment.getOrder().getId(), null);
            }
        }
    }

    PaymentStatus refundPayment(Payment payment) {
        return refundPayment(payment, payment.getAmount());
    }

    PaymentStatus refundPayment(Payment payment, BigDecimal refundAmount) {
        if (payment.getStatus() == PaymentStatus.REFUND_PENDING
            || payment.getStatus() == PaymentStatus.PARTIALLY_REFUNDED
            || payment.getStatus() == PaymentStatus.REFUNDED) {
            return payment.getStatus();
        }
        if (payment.getStatus() != PaymentStatus.SUCCEEDED) {
            throw new InvalidOrderStatusException("Only a successful payment can be refunded.");
        }
        if (refundAmount == null || refundAmount.signum() <= 0 || refundAmount.compareTo(payment.getAmount()) > 0) {
            throw new InvalidOrderStatusException("Refund amount must be positive and cannot exceed the payment.");
        }

        PaymentProvider.RefundResult result = paymentProvider.createRefund(new PaymentProvider.RefundRequest(
            payment.getPaymentIntentReference(),
            payment.getProviderReference(),
            refundAmount,
            StoreCurrency.required(payment.getOrder()).toLowerCase(java.util.Locale.ROOT),
            "commerce-refund-payment-" + payment.getId()
        ));
        if (result.status() != PaymentStatus.REFUND_PENDING
            && result.status() != PaymentStatus.REFUNDED
            && result.status() != PaymentStatus.REFUND_FAILED) {
            throw new PaymentProviderException("Payment provider returned an invalid refund status.");
        }
        if (result.providerReference() == null || result.providerReference().isBlank()) {
            throw new PaymentProviderException("Payment provider returned a refund without a reference.");
        }

        payment.setRefundReference(result.providerReference());
        if (result.paymentIntentReference() != null) {
            payment.setPaymentIntentReference(result.paymentIntentReference());
        }
        PaymentStatus finalStatus = result.status() == PaymentStatus.REFUNDED
            && refundAmount.compareTo(payment.getAmount()) < 0
                ? PaymentStatus.PARTIALLY_REFUNDED
                : result.status();
        payment.setStatus(finalStatus);
        paymentRepository.save(payment);
        activity.record(payment.getOrder(), "PAYMENT", finalStatus.name(), InventoryMovementService.currentActor());
        notificationOutboxService.enqueuePaymentStatus(payment);
        return finalStatus;
    }

    private void handleRefundWebhook(StripeWebhookService.VerifiedPaymentEvent event) {
        if (event.paymentIntentReference() == null || event.paymentIntentReference().isBlank()
            || event.refundReference() == null || event.refundReference().isBlank()
            || event.amountMinor() == null || event.currency() == null) {
            throw new InvalidPaymentWebhookException("Stripe refund webhook is missing required payment details.");
        }

        Payment payment = paymentRepository.findByPaymentIntentReference(event.paymentIntentReference())
            .orElse(null);
        if (payment == null) return;
        orderRepository.findByIdForUpdate(payment.getOrder().getId())
            .orElseThrow(() -> new ResourceNotFoundException(
                "Order not found for Stripe PaymentIntent: " + event.paymentIntentReference()
            ));
        entityManager.refresh(payment, LockModeType.PESSIMISTIC_WRITE);

        if (payment.getRefundReference() != null
            && !payment.getRefundReference().equals(event.refundReference())) {
            return;
        }

        BigDecimal expectedRefundAmount = payment.getAmount();
        if (payment.getOrder().getStatus() == OrderStatus.DELIVERED) {
            expectedRefundAmount = returnRepository.findByOrderId(payment.getOrder().getId())
                .map(OrderReturn::getRefundAmount)
                .orElse(payment.getAmount());
        }
        long expectedAmountMinor = expectedRefundAmount.movePointRight(2).longValueExact();
        if (expectedAmountMinor != event.amountMinor() || payment.getOrder().getCurrency() == null
            || !payment.getOrder().getCurrency().equalsIgnoreCase(event.currency())) {
            throw new InvalidPaymentWebhookException("Stripe refund webhook does not match the stored payment.");
        }
        if (payment.getStatus() == PaymentStatus.PARTIALLY_REFUNDED
            || payment.getStatus() == PaymentStatus.REFUNDED
            || payment.getStatus() == PaymentStatus.REFUND_FAILED) {
            return;
        }
        if (payment.getStatus() != PaymentStatus.SUCCEEDED
            && payment.getStatus() != PaymentStatus.REFUND_PENDING) {
            throw new InvalidPaymentWebhookException("Stripe refund webhook does not match a refundable payment.");
        }

        PaymentStatus refundStatus = event.status() == PaymentStatus.REFUNDED
            && expectedRefundAmount.compareTo(payment.getAmount()) < 0
                ? PaymentStatus.PARTIALLY_REFUNDED
                : event.status();
        PaymentStatus previousStatus = payment.getStatus();
        payment.setRefundReference(event.refundReference());
        payment.setStatus(refundStatus);
        paymentRepository.save(payment);
        if (previousStatus != refundStatus) {
            activity.record(payment.getOrder(), "PAYMENT", refundStatus.name(), null);
        }
        notificationOutboxService.enqueuePaymentStatus(payment);
        Order order = payment.getOrder();
        if (order.getStatus() == OrderStatus.PENDING || order.getStatus() == OrderStatus.CONFIRMED) {
            if (refundStatus == PaymentStatus.REFUNDED) {
                cancellationFinalizer.cancelAndRestoreStock(order.getId(), null);
            }
        } else if (order.getStatus() == OrderStatus.DELIVERED) {
            updateDeliveredReturnStatus(order.getId(), refundStatus);
        }
    }

    private void updateDeliveredReturnStatus(Long orderId, PaymentStatus paymentStatus) {
        ReturnStatus returnStatus = switch (paymentStatus) {
            case REFUND_PENDING -> ReturnStatus.REFUND_PENDING;
            case PARTIALLY_REFUNDED -> ReturnStatus.REFUNDED;
            case REFUNDED -> ReturnStatus.REFUNDED;
            case REFUND_FAILED -> ReturnStatus.REFUND_FAILED;
            default -> null;
        };
        if (returnStatus == null) return;

        OrderReturn orderReturn = returnRepository.findByOrderId(orderId).orElse(null);
        if (orderReturn == null || orderReturn.getStatus() != ReturnStatus.REFUND_PENDING) return;

        if (orderReturn.getStatus() == returnStatus) return;
        orderReturn.setStatus(returnStatus);
        activity.record(orderReturn.getOrder(), "RETURN", returnStatus.name(), null);
        if (returnStatus == ReturnStatus.REFUNDED || returnStatus == ReturnStatus.REFUND_FAILED) {
            orderReturn.setCompletedAt(Instant.now());
        }
        returnRepository.save(orderReturn);
    }

    private String returnUrl(String paymentState, Long orderId) {
        return UriComponentsBuilder.fromUriString(returnBaseUrl)
            .pathSegment("checkout")
            .queryParam("payment", paymentState)
            .queryParam("order_id", orderId)
            .build()
            .toUriString();
    }

    private PaymentResponseDTO toResponse(Payment payment) {
        return new PaymentResponseDTO(
            payment.getId(),
            payment.getOrder().getId(),
            payment.getStatus(),
            payment.getPaymentMethod(),
            payment.getProviderReference(),
            payment.getCheckoutUrl(),
            payment.getRefundReference(),
            payment.getAmount(),
            payment.getCreatedAt()
        );
    }

    private com.example.commerce.entity.User resolveUser(Authentication auth) {
        if (auth == null || auth.getName() == null
            || auth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken) {
            throw new AccessDeniedException("Authentication required");
        }
        return userRepository.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }

    private void authorizeOrder(Order order, Authentication auth, String guestAccessToken) {
        if (order.getUser() != null && auth != null && auth.getName() != null
            && !(auth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken)) {
            var user = resolveUser(auth);
            if (order.getUser().getId().equals(user.getId())) return;
        }
        if (order.getUser() == null && order.getGuestAccessTokenHash() != null
            && guestAccessToken != null && !guestAccessToken.isBlank()) {
            byte[] expected = order.getGuestAccessTokenHash().getBytes(StandardCharsets.US_ASCII);
            byte[] provided = GuestOrderService.hash(guestAccessToken).getBytes(StandardCharsets.US_ASCII);
            if (MessageDigest.isEqual(expected, provided)) return;
        }
        throw new AccessDeniedException("You do not have access to this order");
    }
}