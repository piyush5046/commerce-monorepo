package com.example.commerce.service;

import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.PaymentRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UnpaidOrderExpirationProcessor {

    private static final List<OrderStatus> ACTIVE_ORDER_STATUSES = List.of(
        OrderStatus.PENDING,
        OrderStatus.CONFIRMED
    );
    private static final List<PaymentStatus> UNPAID_PAYMENT_STATUSES = List.of(
        PaymentStatus.PENDING,
        PaymentStatus.FAILED
    );

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentProvider paymentProvider;
    private final OrderCancellationFinalizer cancellationFinalizer;
    private final NotificationOutboxService notificationOutboxService;
    private final Duration unpaidTimeout;
    private final OrderActivityService activity;

    public UnpaidOrderExpirationProcessor(
        OrderRepository orderRepository,
        PaymentRepository paymentRepository,
        PaymentProvider paymentProvider,
        OrderCancellationFinalizer cancellationFinalizer,
        NotificationOutboxService notificationOutboxService,
        OrderActivityService activity,
        @Value("${app.orders.unpaid-timeout:PT24H}") Duration unpaidTimeout
    ) {
        if (unpaidTimeout.isNegative() || unpaidTimeout.isZero()) {
            throw new IllegalArgumentException("Unpaid order timeout must be greater than zero.");
        }
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.paymentProvider = paymentProvider;
        this.cancellationFinalizer = cancellationFinalizer;
        this.notificationOutboxService = notificationOutboxService;
        this.activity = activity;
        this.unpaidTimeout = unpaidTimeout;
    }

    @Transactional
    public boolean expireIfOverdue(Long orderId, Instant now) {
        var order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || !ACTIVE_ORDER_STATUSES.contains(order.getStatus())
            || order.getCreatedAt().isAfter(now.minus(unpaidTimeout))) {
            return false;
        }

        var payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
            .orElse(null);
        if (payment != null) {
            if (payment.getStatus() == PaymentStatus.PENDING) {
                if (!paymentProvider.expireCheckoutSession(payment.getProviderReference())) return false;
                payment.setStatus(PaymentStatus.FAILED);
                paymentRepository.save(payment);
                activity.record(order, "PAYMENT", PaymentStatus.FAILED.name(), null);
                notificationOutboxService.enqueuePaymentStatus(payment);
            } else if (payment.getStatus() != PaymentStatus.FAILED) {
                return false;
            }
        }

        cancellationFinalizer.cancelAndRestoreStock(orderId, null);
        return true;
    }
}
