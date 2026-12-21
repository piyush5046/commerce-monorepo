package com.example.commerce.service;

import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.exception.PaymentProviderException;
import com.example.commerce.repository.OrderRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class UnpaidOrderExpirationScheduler {

    private static final Logger logger = LoggerFactory.getLogger(UnpaidOrderExpirationScheduler.class);
    private static final int BATCH_SIZE = 50;
    private static final List<OrderStatus> ACTIVE_ORDER_STATUSES = List.of(
        OrderStatus.PENDING,
        OrderStatus.CONFIRMED
    );
    private static final List<PaymentStatus> UNPAID_PAYMENT_STATUSES = List.of(
        PaymentStatus.PENDING,
        PaymentStatus.FAILED
    );

    private final OrderRepository orderRepository;
    private final UnpaidOrderExpirationProcessor expirationProcessor;
    private final Duration unpaidTimeout;

    public UnpaidOrderExpirationScheduler(
        OrderRepository orderRepository,
        UnpaidOrderExpirationProcessor expirationProcessor,
        @Value("${app.orders.unpaid-timeout:PT24H}") Duration unpaidTimeout
    ) {
        this.orderRepository = orderRepository;
        this.expirationProcessor = expirationProcessor;
        this.unpaidTimeout = unpaidTimeout;
    }

    @Scheduled(fixedDelayString = "${app.orders.expiration-scan-interval-ms:60000}")
    public void expireOverdueOrders() {
        Instant now = Instant.now();
        Instant cutoff = now.minus(unpaidTimeout);
        long afterId = 0;
        List<Long> orderIds;
        do {
            orderIds = orderRepository.findUnpaidOrderIdsBefore(
                afterId,
                ACTIVE_ORDER_STATUSES,
                cutoff,
                UNPAID_PAYMENT_STATUSES,
                PageRequest.of(0, BATCH_SIZE)
            );
            for (Long orderId : orderIds) {
                try {
                    if (expirationProcessor.expireIfOverdue(orderId, now)) {
                        logger.info("Expired unpaid order {}", orderId);
                    }
                } catch (PaymentProviderException ex) {
                    logger.warn(
                        "Could not expire payment session for overdue order {} ({})",
                        orderId,
                        ex.getClass().getSimpleName()
                    );
                }
            }
            if (!orderIds.isEmpty()) afterId = orderIds.getLast();
        } while (orderIds.size() == BATCH_SIZE);
    }
}
