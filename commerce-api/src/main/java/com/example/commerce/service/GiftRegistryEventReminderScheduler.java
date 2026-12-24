package com.example.commerce.service;

import java.time.Instant;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.notifications.enabled", havingValue = "true")
public class GiftRegistryEventReminderScheduler {

    private static final Logger logger = LoggerFactory.getLogger(GiftRegistryEventReminderScheduler.class);

    private final GiftRegistryEventReminderService reminders;

    public GiftRegistryEventReminderScheduler(GiftRegistryEventReminderService reminders) {
        this.reminders = reminders;
    }

    @Scheduled(fixedDelayString = "${app.gift-registry-reminders.scan-interval-ms:3600000}")
    public void queueDueReminders() {
        int queued = reminders.queueDueReminders(LocalDate.now(), Instant.now());
        if (queued > 0) logger.info("Queued {} gift registry event reminder(s)", queued);
    }
}
