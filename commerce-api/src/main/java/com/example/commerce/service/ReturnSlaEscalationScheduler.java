package com.example.commerce.service;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.notifications.enabled", havingValue = "true")
public class ReturnSlaEscalationScheduler {
    private static final Logger logger = LoggerFactory.getLogger(ReturnSlaEscalationScheduler.class);
    private final ReturnSlaEscalationService escalationService;

    public ReturnSlaEscalationScheduler(ReturnSlaEscalationService escalationService) {
        this.escalationService = escalationService;
    }

    @Scheduled(fixedDelayString = "${app.returns.sla.scan-interval-ms:60000}")
    public void scanOverdueReturns() {
        int created = escalationService.scan(Instant.now());
        if (created > 0) logger.info("Queued {} return SLA escalation notification(s)", created);
    }
}
