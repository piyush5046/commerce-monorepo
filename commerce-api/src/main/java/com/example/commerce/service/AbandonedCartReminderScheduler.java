package com.example.commerce.service;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.notifications.enabled", havingValue = "true")
public class AbandonedCartReminderScheduler {
    private static final Logger logger = LoggerFactory.getLogger(AbandonedCartReminderScheduler.class);
    private final AbandonedCartReminderService reminders;

    public AbandonedCartReminderScheduler(AbandonedCartReminderService reminders) {
        this.reminders = reminders;
    }

    @Scheduled(fixedDelayString = "${app.cart-reminders.scan-interval-ms:60000}")
    public void queueDueReminders() {
        int queued = reminders.queueDueReminders(Instant.now());
        if (queued > 0) logger.info("Queued {} abandoned-cart reminder(s)", queued);
    }
}
