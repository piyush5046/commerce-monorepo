package com.example.commerce.service;

import com.example.commerce.entity.NotificationOutboxEntry;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.notifications.enabled", havingValue = "true")
public class EmailNotificationDispatcher {

    private static final Logger logger = LoggerFactory.getLogger(EmailNotificationDispatcher.class);

    private final NotificationOutboxService outboxService;
    private final AbandonedCartReminderService cartReminders;
    private final GiftRegistryEventReminderService giftRegistryReminders;
    private final PurchaseOrderOverdueAlertService purchaseOrderAlerts;
    private final PurchaseOrderFollowUpAlertService purchaseOrderFollowUpAlerts;
    private final JavaMailSender mailSender;
    private final String fromAddress;

    public EmailNotificationDispatcher(
        NotificationOutboxService outboxService,
        AbandonedCartReminderService cartReminders,
        GiftRegistryEventReminderService giftRegistryReminders,
        PurchaseOrderOverdueAlertService purchaseOrderAlerts,
        PurchaseOrderFollowUpAlertService purchaseOrderFollowUpAlerts,
        JavaMailSender mailSender,
        @Value("${app.notifications.from:no-reply@example.com}") String fromAddress
    ) {
        this.outboxService = outboxService;
        this.cartReminders = cartReminders;
        this.giftRegistryReminders = giftRegistryReminders;
        this.purchaseOrderAlerts = purchaseOrderAlerts;
        this.purchaseOrderFollowUpAlerts = purchaseOrderFollowUpAlerts;
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Scheduled(fixedDelayString = "${app.notifications.dispatch-interval-ms:5000}")
    public void dispatchPending() {
        Instant now = Instant.now();
        outboxService.failExpiredClaims(now);
        for (Long id : outboxService.findDueIds(now)) {
            NotificationOutboxEntry entry = outboxService.claim(id, now, now.plus(5, ChronoUnit.MINUTES))
                .orElse(null);
            if (entry == null) continue;
            if (AbandonedCartReminderService.isReminderEvent(entry.getEventKey())
                && !cartReminders.isCurrentReminder(entry.getEventKey())) {
                outboxService.cancelClaimedCartReminder(entry);
                continue;
            }
            if (GiftRegistryEventReminderService.isReminderEvent(entry.getEventKey())
                && !giftRegistryReminders.isCurrentReminder(entry.getEventKey(), LocalDate.now())) {
                outboxService.cancelClaimedEventReminder(entry);
                continue;
            }
            if ((PurchaseOrderOverdueAlertService.isOverdueAlert(entry.getEventKey())
                    && !purchaseOrderAlerts.isCurrentAlert(entry, LocalDate.now(ZoneOffset.UTC)))
                || (PurchaseOrderFollowUpAlertService.isFollowUpAlert(entry.getEventKey())
                    && !purchaseOrderFollowUpAlerts.isCurrentAlert(entry, LocalDate.now(ZoneOffset.UTC)))) {
                if (!outboxService.cancelClaimedPurchaseOrderAlert(entry)) {
                    logger.warn("Stale purchase order notification {} lost its outbox claim", entry.getId());
                }
                continue;
            }

            try {
                send(entry);
                if (!outboxService.markSent(entry, Instant.now())) {
                    logger.warn("Email notification {} was sent but its outbox claim was lost", entry.getId());
                }
            } catch (MailException ex) {
                if (!outboxService.recordFailure(entry, ex.getClass().getSimpleName(), Instant.now())) {
                    logger.warn("Email notification {} failed but its outbox claim was lost", entry.getId());
                }
                logger.warn(
                    "Email notification {} delivery attempt failed ({})",
                    entry.getId(),
                    ex.getClass().getSimpleName()
                );
            }
        }
    }

    private void send(NotificationOutboxEntry entry) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(entry.getRecipientEmail());
        message.setSubject(entry.getSubject());
        message.setText(entry.getBodyText());
        mailSender.send(message);
    }
}
