package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.commerce.entity.NotificationOutboxEntry;
import com.example.commerce.entity.NotificationOutboxStatus;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.service.AdminNotificationService;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=${SPRING_DATASOURCE_URL}",
    "spring.datasource.username=${DB_USERNAME}",
    "spring.datasource.password=${DB_PASSWORD}"
})
@EnabledIfSystemProperty(named = "mysql.integration", matches = "true")
class AdminNotificationConcurrencyMysqlIntegrationTest {
    @Autowired NotificationOutboxRepository outbox;
    @Autowired AdminNotificationService notifications;

    @Test
    void competingRetriesQueueTheFailureOnlyOnce() throws Exception {
        NotificationOutboxEntry entry = new NotificationOutboxEntry();
        entry.setEventKey("retry-race-" + UUID.randomUUID());
        entry.setRecipientEmail("recipient@example.com");
        entry.setSubject("Test");
        entry.setBodyText("Test body");
        entry.setStatus(NotificationOutboxStatus.FAILED);
        entry.setAttempts(5);
        Long id = outbox.saveAndFlush(entry).getId();
        var executor = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> retry(id, ready, start));
            var second = executor.submit(() -> retry(id, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS)).isEqualTo(1);
            var updated = outbox.findById(id).orElseThrow();
            assertThat(updated.getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);
            assertThat(updated.getRetryGeneration()).isEqualTo(1);
            assertThat(updated.getAttempts()).isZero();
        } finally {
            start.countDown();
            executor.shutdown();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
            outbox.deleteById(id);
        }
    }

    private int retry(Long id, CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Retry race did not start");
        try {
            notifications.retry(id, 0);
            return 1;
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value() != 409) throw ex;
            return 0;
        }
    }
}
