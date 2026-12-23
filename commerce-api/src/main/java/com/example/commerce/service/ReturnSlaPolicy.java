package com.example.commerce.service;

import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.ReturnStatus;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ReturnSlaPolicy {
    private final Duration reviewTimeout;
    private final Duration transitTimeout;
    private final Duration inspectionTimeout;
    private final Duration followUpDelay;

    public ReturnSlaPolicy(
        @Value("${app.returns.sla.review-timeout:PT24H}") Duration reviewTimeout,
        @Value("${app.returns.sla.transit-timeout:P7D}") Duration transitTimeout,
        @Value("${app.returns.sla.inspection-timeout:PT48H}") Duration inspectionTimeout,
        @Value("${app.returns.sla.followup-delay:PT48H}") Duration followUpDelay
    ) {
        if (reviewTimeout.isNegative() || reviewTimeout.isZero()
            || transitTimeout.isNegative() || transitTimeout.isZero()
            || inspectionTimeout.isNegative() || inspectionTimeout.isZero()
            || followUpDelay.isNegative() || followUpDelay.isZero()) {
            throw new IllegalArgumentException("Return SLA timeouts must be greater than zero.");
        }
        this.reviewTimeout = reviewTimeout;
        this.transitTimeout = transitTimeout;
        this.inspectionTimeout = inspectionTimeout;
        this.followUpDelay = followUpDelay;
    }

    public Duration reviewTimeout() { return reviewTimeout; }
    public Duration transitTimeout() { return transitTimeout; }
    public Duration inspectionTimeout() { return inspectionTimeout; }

    public Instant dueAt(OrderReturn orderReturn) {
        return switch (orderReturn.getStatus()) {
            case REQUESTED -> orderReturn.getRequestedAt().plus(reviewTimeout);
            case IN_TRANSIT -> orderReturn.getInTransitAt() == null
                ? null
                : orderReturn.getInTransitAt().plus(transitTimeout);
            case RECEIVED -> orderReturn.getReceivedAt() == null
                ? null
                : orderReturn.getReceivedAt().plus(inspectionTimeout);
            default -> null;
        };
    }

    public boolean isOverdue(OrderReturn orderReturn, Instant now) {
        Instant dueAt = dueAt(orderReturn);
        return dueAt != null && !dueAt.isAfter(now);
    }

    public boolean isFollowUpDue(Instant dueAt, Instant now) {
        return !dueAt.plus(followUpDelay).isAfter(now);
    }
}
