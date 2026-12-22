package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.commerce.entity.NotificationOutboxStatus;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.User;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.service.NotificationOutboxService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:notification_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@Transactional
class NotificationOutboxIntegrationTest {

    @Autowired NotificationOutboxRepository outboxRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired UserRepository userRepository;
    @Autowired NotificationOutboxService outboxService;

    @Test
    void shouldQueueIdempotentlyAndRetryAnEmailBeforeMarkingItSent() {
        User user = new User();
        user.setEmail("notifications-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("test-password-hash");
        user = userRepository.saveAndFlush(user);

        Order order = new Order();
        order.setOrderNumber("ORD-" + UUID.randomUUID());
        order.setIdempotencyKey(UUID.randomUUID().toString());
        order.setStatus(OrderStatus.SHIPPED);
        order.setTotalAmount(new BigDecimal("19.99"));
        order.setCarrier("UPS");
        order.setTrackingNumber("TRACK-123");
        order.setUser(user);
        order = orderRepository.saveAndFlush(order);

        outboxService.enqueueOrderStatus(order, OrderStatus.SHIPPED);
        outboxService.enqueueOrderStatus(order, OrderStatus.SHIPPED);

        var entry = outboxRepository.findByEventKey("order:" + order.getId() + ":SHIPPED").orElseThrow();
        assertThat(entry.getRecipientEmail()).isEqualTo(user.getEmail());
        assertThat(entry.getBodyText()).contains("UPS", "TRACK-123");
        assertThat(entry.getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);

        Instant firstAttempt = Instant.now().truncatedTo(ChronoUnit.SECONDS).plusSeconds(5);
        assertThat(outboxService.findDueIds(firstAttempt)).containsExactly(entry.getId());
        var claimed = outboxService.claim(
            entry.getId(),
            firstAttempt,
            firstAttempt.plus(5, ChronoUnit.MINUTES)
        ).orElseThrow();
        assertThat(claimed.getAttempts()).isEqualTo(1);
        assertThat(claimed.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSING);

        assertThat(outboxService.recordFailure(claimed, "MailSendException", firstAttempt)).isTrue();
        var retry = outboxRepository.findById(entry.getId()).orElseThrow();
        assertThat(retry.getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);
        assertThat(retry.getNextAttemptAt()).isEqualTo(firstAttempt.plusSeconds(30));
        assertThat(outboxService.findDueIds(firstAttempt.plusSeconds(29))).doesNotContain(entry.getId());

        Instant retryTime = retry.getNextAttemptAt();
        var retryClaim = outboxService.claim(
            entry.getId(),
            retryTime,
            retryTime.plus(5, ChronoUnit.MINUTES)
        ).orElseThrow();
        assertThat(outboxService.markSent(retryClaim, retryTime)).isTrue();
        assertThat(outboxRepository.findById(entry.getId()).orElseThrow().getStatus())
            .isEqualTo(NotificationOutboxStatus.SENT);
    }

}
