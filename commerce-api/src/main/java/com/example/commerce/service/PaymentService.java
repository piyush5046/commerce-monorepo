package com.example.commerce.service;

import com.example.commerce.dto.PaymentResponseDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.UserRepository;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final PaymentProvider paymentProvider;

    public PaymentService(
        PaymentRepository paymentRepository,
        OrderRepository orderRepository,
        UserRepository userRepository,
        PaymentProvider paymentProvider
    ) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.paymentProvider = paymentProvider;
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

        var existing = paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId);
        if (existing.isPresent() && existing.get().getStatus() == PaymentStatus.SUCCEEDED) {
            return toResponse(existing.get());
        }

        var result = paymentProvider.charge(paymentMethod, order.getTotalAmount(), key);

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setPaymentMethod(paymentMethod);
        payment.setIdempotencyKey(key);
        payment.setProviderReference(result.providerReference());
        payment.setStatus(result.succeeded() ? PaymentStatus.SUCCEEDED : PaymentStatus.FAILED);

        Payment saved = paymentRepository.save(payment);
        if (!result.succeeded()) {
            return toResponse(saved);
        }
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PaymentResponseDTO getPayment(Long orderId, Authentication auth) {
        var user = resolveUser(auth);
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (!order.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You do not have access to this order");
        }

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Payment not found for order id: " + orderId));
        return toResponse(payment);
    }

    private PaymentResponseDTO toResponse(Payment payment) {
        return new PaymentResponseDTO(
            payment.getId(),
            payment.getOrder().getId(),
            payment.getStatus(),
            payment.getPaymentMethod(),
            payment.getProviderReference(),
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