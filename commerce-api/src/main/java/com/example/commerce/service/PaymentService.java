package com.example.commerce.service;

import com.example.commerce.dto.PaymentResponseDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.UserRepository;
import java.util.Locale;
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
    private final UserRepository userRepository;
    private final PaymentProvider paymentProvider;
    private final StripeWebhookService stripeWebhookService;
    private final String returnBaseUrl;
    private final String currency;

    public PaymentService(
        PaymentRepository paymentRepository,
        OrderRepository orderRepository,
        UserRepository userRepository,
        PaymentProvider paymentProvider,
        StripeWebhookService stripeWebhookService,
        @Value("${app.payment.return-base-url:http://localhost:4200}") String returnBaseUrl,
        @Value("${app.stripe.currency:usd}") String currency
    ) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.paymentProvider = paymentProvider;
        this.stripeWebhookService = stripeWebhookService;
        this.returnBaseUrl = returnBaseUrl;
        this.currency = currency.toLowerCase(Locale.ROOT);
    }

    @Transactional
    public PaymentResponseDTO payOrder(Long orderId, String idempotencyKey, String paymentMethod, Authentication auth) {
        var user = resolveUser(auth);

        String key = idempotencyKey == null || idempotencyKey.isBlank()
            ? UUID.randomUUID().toString()
            : idempotencyKey.trim();

        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (!order.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You do not have access to this order");
        }

        var replay = paymentRepository.findByIdempotencyKey(key);
        if (replay.isPresent()) {
            if (!replay.get().getOrder().getUser().getId().equals(user.getId())) {
                throw new AccessDeniedException("You cannot access another user's payment");
            }
            if (!replay.get().getOrder().getId().equals(orderId)) {
                throw new IllegalArgumentException("Idempotency key was already used for another order");
            }
            if (!replay.get().getPaymentMethod().equalsIgnoreCase(paymentMethod)) {
                throw new IllegalArgumentException("Idempotency key was already used with a different payment method");
            }
            return toResponse(replay.get());
        }

        var existing = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId);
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
            currency,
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

        return toResponse(paymentRepository.save(payment));
    }

    @Transactional(readOnly = true)
    public PaymentResponseDTO getPayment(Long orderId, Authentication auth) {
        var user = resolveUser(auth);
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (!order.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You do not have access to this order");
        }

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Payment not found for order id: " + orderId));
        return toResponse(payment);
    }

    @Transactional
    public void handleStripeWebhook(String payload, String signature) {
        StripeWebhookService.VerifiedPaymentEvent event = stripeWebhookService.verify(payload, signature);
        if (event.status() == null) return;

        Payment payment = paymentRepository.findByProviderReference(event.sessionId())
            .orElseThrow(() -> new ResourceNotFoundException(
                "Payment not found for Stripe Checkout Session: " + event.sessionId()
            ));

        long expectedAmountMinor = payment.getAmount().movePointRight(2).longValueExact();
        if (!"STRIPE".equalsIgnoreCase(payment.getPaymentMethod())
            || !payment.getOrder().getId().equals(event.orderId())
            || event.amountMinor() == null
            || expectedAmountMinor != event.amountMinor()
            || !currency.equalsIgnoreCase(event.currency())) {
            throw new InvalidPaymentWebhookException("Stripe webhook does not match the stored payment.");
        }

        if (payment.getStatus() == PaymentStatus.PENDING) {
            payment.setStatus(event.status());
            paymentRepository.save(payment);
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
            payment.getAmount(),
            payment.getCreatedAt()
        );
    }

    private com.example.commerce.entity.User resolveUser(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return userRepository.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }
}