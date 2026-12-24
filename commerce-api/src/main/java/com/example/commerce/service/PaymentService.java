package com.example.commerce.service;

import com.example.commerce.dto.PaymentResponseDTO;
import com.example.commerce.config.StoreCurrency;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentRefund;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.RefundStatus;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.PaymentRefundRepository;
import com.example.commerce.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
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
    private final PaymentRefundRepository refundRepository;
    private final UserRepository userRepository;
    private final PaymentProvider paymentProvider;
    private final StripeWebhookService stripeWebhookService;
    private final OrderCancellationFinalizer cancellationFinalizer;
    private final NotificationOutboxService notificationOutboxService;
    private final EntityManager entityManager;
    private final OrderActivityService activity;
    private final String returnBaseUrl;
    private final GiftRegistryPurchaseService giftRegistryPurchases;

    public PaymentService(
        PaymentRepository paymentRepository,
        OrderRepository orderRepository,
        PaymentRefundRepository refundRepository,
        UserRepository userRepository,
        PaymentProvider paymentProvider,
        StripeWebhookService stripeWebhookService,
        OrderCancellationFinalizer cancellationFinalizer,
        NotificationOutboxService notificationOutboxService,
        EntityManager entityManager,
        OrderActivityService activity,
        @Value("${app.payment.return-base-url:http://localhost:4200}") String returnBaseUrl,
        GiftRegistryPurchaseService giftRegistryPurchases
    ) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.refundRepository = refundRepository;
        this.userRepository = userRepository;
        this.paymentProvider = paymentProvider;
        this.stripeWebhookService = stripeWebhookService;
        this.cancellationFinalizer = cancellationFinalizer;
        this.notificationOutboxService = notificationOutboxService;
        this.entityManager = entityManager;
        this.activity = activity;
        this.returnBaseUrl = returnBaseUrl;
        this.giftRegistryPurchases = giftRegistryPurchases;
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
        if (savedPayment.getStatus() == PaymentStatus.SUCCEEDED) {
            giftRegistryPurchases.markClaimsPurchased(order.getId());
        }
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
            if (event.status() == PaymentStatus.SUCCEEDED) {
                giftRegistryPurchases.markClaimsPurchased(payment.getOrder().getId());
            }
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
        return refundPayment(payment, payment.getAmount(), null);
    }

    PaymentStatus refundPayment(Payment payment, BigDecimal refundAmount, OrderReturn orderReturn) {
        if (refundAmount == null || refundAmount.signum() <= 0 || refundAmount.compareTo(payment.getAmount()) > 0) {
            throw new InvalidOrderStatusException("Refund amount must be positive and cannot exceed the payment.");
        }
        List<PaymentRefund> refunds = refundRepository.findByPaymentIdOrderByCreatedAtAscIdAsc(payment.getId());
        BigDecimal reservedAmount = refunds.stream()
            .filter(refund -> refund.getStatus() != RefundStatus.FAILED)
            .map(PaymentRefund::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (reservedAmount.add(refundAmount).compareTo(payment.getAmount()) > 0) {
            throw new InvalidOrderStatusException("The remaining payment balance is insufficient for this refund.");
        }

        String idempotencyKey = "commerce-refund-payment-" + payment.getId()
            + (orderReturn == null ? "-full" : "-return-" + orderReturn.getId());
        PaymentProvider.RefundResult result = paymentProvider.createRefund(new PaymentProvider.RefundRequest(
            payment.getPaymentIntentReference(),
            payment.getProviderReference(),
            refundAmount,
            StoreCurrency.required(payment.getOrder()).toLowerCase(java.util.Locale.ROOT),
            idempotencyKey
        ));
        if (result.status() != PaymentStatus.REFUND_PENDING
            && result.status() != PaymentStatus.REFUNDED
            && result.status() != PaymentStatus.REFUND_FAILED) {
            throw new PaymentProviderException("Payment provider returned an invalid refund status.");
        }
        if (result.providerReference() == null || result.providerReference().isBlank()) {
            throw new PaymentProviderException("Payment provider returned a refund without a reference.");
        }

        RefundStatus refundStatus = switch (result.status()) {
            case REFUND_PENDING -> RefundStatus.PENDING;
            case REFUNDED -> RefundStatus.SUCCEEDED;
            case REFUND_FAILED -> RefundStatus.FAILED;
            default -> throw new PaymentProviderException("Payment provider returned an invalid refund status.");
        };
        PaymentRefund refund = new PaymentRefund();
        refund.setPayment(payment);
        refund.setOrderReturn(orderReturn);
        refund.setAmount(refundAmount);
        refund.setStatus(refundStatus);
        refund.setProviderReference(result.providerReference());
        refundRepository.saveAndFlush(refund);

        PaymentStatus previousStatus = payment.getStatus();
        payment.setRefundReference(result.providerReference());
        if (result.paymentIntentReference() != null) {
            payment.setPaymentIntentReference(result.paymentIntentReference());
        }
        PaymentStatus aggregateStatus = aggregateRefundStatus(payment, refundsWith(refunds, refund));
        payment.setStatus(aggregateStatus);
        paymentRepository.save(payment);
        if (previousStatus != aggregateStatus) {
            activity.record(payment.getOrder(), "PAYMENT", aggregateStatus.name(),
                InventoryMovementService.currentActor());
        }
        enqueueRefundNotification(payment, refund);
        return result.status();
    }

    private void handleRefundWebhook(StripeWebhookService.VerifiedPaymentEvent event) {
        if (event.paymentIntentReference() == null || event.paymentIntentReference().isBlank()
            || event.refundReference() == null || event.refundReference().isBlank()
            || event.amountMinor() == null || event.currency() == null) {
            throw new InvalidPaymentWebhookException("Stripe refund webhook is missing required payment details.");
        }

        PaymentRefund refund = refundRepository.findByProviderReference(event.refundReference())
            .orElse(null);
        if (refund == null) return;
        Payment payment = refund.getPayment();
        if (!event.paymentIntentReference().equals(payment.getPaymentIntentReference())) return;
        orderRepository.findByIdForUpdate(payment.getOrder().getId())
            .orElseThrow(() -> new ResourceNotFoundException(
                "Order not found for Stripe PaymentIntent: " + event.paymentIntentReference()
            ));
        entityManager.refresh(payment, LockModeType.PESSIMISTIC_WRITE);

        long expectedAmountMinor = refund.getAmount().movePointRight(2).longValueExact();
        if (expectedAmountMinor != event.amountMinor() || payment.getOrder().getCurrency() == null
            || !payment.getOrder().getCurrency().equalsIgnoreCase(event.currency())) {
            throw new InvalidPaymentWebhookException("Stripe refund webhook does not match the stored payment.");
        }
        RefundStatus refundStatus = switch (event.status()) {
            case REFUND_PENDING -> RefundStatus.PENDING;
            case REFUNDED -> RefundStatus.SUCCEEDED;
            case REFUND_FAILED -> RefundStatus.FAILED;
            default -> throw new InvalidPaymentWebhookException("Stripe refund webhook has an invalid status.");
        };
        if (refund.getStatus() == refundStatus) {
            return;
        }
        PaymentStatus previousStatus = payment.getStatus();
        refund.setStatus(refundStatus);
        refundRepository.save(refund);
        List<PaymentRefund> refunds = refundRepository.findByPaymentIdOrderByCreatedAtAscIdAsc(payment.getId());
        PaymentStatus aggregateStatus = aggregateRefundStatus(payment, refunds);
        payment.setRefundReference(event.refundReference());
        payment.setStatus(aggregateStatus);
        paymentRepository.saveAndFlush(payment);
        if (previousStatus != aggregateStatus) {
            activity.record(payment.getOrder(), "PAYMENT", aggregateStatus.name(), null);
        }
        enqueueRefundNotification(payment, refund);
        Order order = payment.getOrder();
        if (refund.getOrderReturn() != null) {
            updateReturnStatus(refund.getOrderReturn(), refundStatus);
        } else if (refundStatus == RefundStatus.SUCCEEDED
            && refund.getAmount().compareTo(payment.getAmount()) == 0
            && (order.getStatus() == OrderStatus.PENDING || order.getStatus() == OrderStatus.CONFIRMED)) {
            cancellationFinalizer.cancelAndRestoreStock(order.getId(), null);
        }
    }

    private void updateReturnStatus(OrderReturn orderReturn, RefundStatus refundStatus) {
        ReturnStatus returnStatus = switch (refundStatus) {
            case PENDING -> ReturnStatus.REFUND_PENDING;
            case SUCCEEDED -> ReturnStatus.REFUNDED;
            case FAILED -> ReturnStatus.REFUND_FAILED;
        };

        if (orderReturn.getStatus() == returnStatus) return;
        orderReturn.setStatus(returnStatus);
        activity.record(orderReturn.getOrder(), "RETURN", returnStatus.name(), null);
        if (returnStatus == ReturnStatus.REFUNDED || returnStatus == ReturnStatus.REFUND_FAILED) {
            orderReturn.setCompletedAt(Instant.now());
        }
    }

    private PaymentStatus aggregateRefundStatus(Payment payment, List<PaymentRefund> refunds) {
        BigDecimal succeeded = refunds.stream()
            .filter(refund -> refund.getStatus() == RefundStatus.SUCCEEDED)
            .map(PaymentRefund::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (succeeded.compareTo(payment.getAmount()) >= 0) return PaymentStatus.REFUNDED;
        if (refunds.stream().anyMatch(refund -> refund.getStatus() == RefundStatus.PENDING)) {
            return PaymentStatus.REFUND_PENDING;
        }
        if (succeeded.signum() > 0) return PaymentStatus.PARTIALLY_REFUNDED;
        if (refunds.stream().anyMatch(refund -> refund.getStatus() == RefundStatus.FAILED)) {
            return PaymentStatus.REFUND_FAILED;
        }
        return PaymentStatus.SUCCEEDED;
    }

    private List<PaymentRefund> refundsWith(List<PaymentRefund> refunds, PaymentRefund refund) {
        java.util.ArrayList<PaymentRefund> result = new java.util.ArrayList<>(refunds);
        result.add(refund);
        return result;
    }

    private void enqueueRefundNotification(Payment payment, PaymentRefund refund) {
        if (refund.getAmount().compareTo(payment.getAmount()) == 0) {
            notificationOutboxService.enqueuePaymentStatus(payment);
        } else {
            notificationOutboxService.enqueuePaymentRefundStatus(refund);
        }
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