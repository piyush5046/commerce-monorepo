package com.example.commerce.service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.notifications.enabled", havingValue = "true")
public class PurchaseOrderFollowUpAlertScheduler {
    private static final Logger logger = LoggerFactory.getLogger(PurchaseOrderFollowUpAlertScheduler.class);
    private final PurchaseOrderFollowUpAlertService alerts;

    public PurchaseOrderFollowUpAlertScheduler(PurchaseOrderFollowUpAlertService alerts) {
        this.alerts = alerts;
    }

    @Scheduled(fixedDelayString = "${app.purchase-orders.follow-up-scan-interval-ms:3600000}")
    public void scanDueFollowUps() {
        int queued = alerts.scan(LocalDate.now(ZoneOffset.UTC));
        if (queued > 0) logger.info("Queued {} purchase order follow-up notification(s)", queued);
    }
}
