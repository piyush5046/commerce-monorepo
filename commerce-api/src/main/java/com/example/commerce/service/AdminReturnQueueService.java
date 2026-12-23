package com.example.commerce.service;

import com.example.commerce.dto.AdminReturnQueueItemDTO;
import com.example.commerce.dto.AdminReturnQueuePageDTO;
import com.example.commerce.dto.ReturnItemResponseDTO;
import com.example.commerce.dto.ReturnRequestResponseDTO;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.repository.OrderReturnRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminReturnQueueService {
    private final OrderReturnRepository returns;
    private final CarrierTrackingLinkService trackingLinks;
    private final Duration reviewTimeout;
    private final Duration transitTimeout;
    private final Duration inspectionTimeout;

    public AdminReturnQueueService(
        OrderReturnRepository returns,
        CarrierTrackingLinkService trackingLinks,
        @Value("${app.returns.sla.review-timeout:PT24H}") Duration reviewTimeout,
        @Value("${app.returns.sla.transit-timeout:P7D}") Duration transitTimeout,
        @Value("${app.returns.sla.inspection-timeout:PT48H}") Duration inspectionTimeout
    ) {
        if (reviewTimeout.isNegative() || reviewTimeout.isZero()
            || transitTimeout.isNegative() || transitTimeout.isZero()
            || inspectionTimeout.isNegative() || inspectionTimeout.isZero()) {
            throw new IllegalArgumentException("Return SLA timeouts must be greater than zero.");
        }
        this.returns = returns;
        this.trackingLinks = trackingLinks;
        this.reviewTimeout = reviewTimeout;
        this.transitTimeout = transitTimeout;
        this.inspectionTimeout = inspectionTimeout;
    }

    @Transactional(readOnly = true)
    public AdminReturnQueuePageDTO list(ReturnStatus status, Pageable pageable, Authentication auth) {
        if (auth == null || auth.getAuthorities().stream()
            .noneMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) {
            throw new AccessDeniedException("Only administrators can view the return queue");
        }

        Page<OrderReturn> page = status == null
            ? returns.findAll(pageable)
            : returns.findByStatus(status, pageable);
        List<Long> ids = page.getContent().stream().map(OrderReturn::getId).toList();
        Map<Long, OrderReturn> detailsById = ids.isEmpty()
            ? Map.of()
            : returns.findByIdIn(ids).stream().collect(
                Collectors.toMap(OrderReturn::getId, item -> item, (first, duplicate) -> first)
            );

        Map<ReturnStatus, Long> counts = new EnumMap<>(ReturnStatus.class);
        for (ReturnStatus returnStatus : ReturnStatus.values()) counts.put(returnStatus, 0L);
        returns.countGroupedByStatus().forEach(count -> counts.put(count.getStatus(), count.getTotal()));
        Instant now = Instant.now();
        long overdueCount = returns.countOverdue(
            ReturnStatus.REQUESTED,
            now.minus(reviewTimeout),
            ReturnStatus.IN_TRANSIT,
            now.minus(transitTimeout),
            ReturnStatus.RECEIVED,
            now.minus(inspectionTimeout)
        );

        return new AdminReturnQueuePageDTO(
            ids.stream().map(id -> {
                OrderReturn orderReturn = detailsById.get(id);
                if (orderReturn == null) {
                    throw new IllegalStateException("A return disappeared while loading the queue.");
                }
                return toResponse(orderReturn, now);
            }).toList(),
            counts,
            overdueCount,
            page.getNumber(),
            page.getSize(),
            page.getTotalElements(),
            page.getTotalPages()
        );
    }

    private AdminReturnQueueItemDTO toResponse(OrderReturn orderReturn, Instant now) {
        var order = orderReturn.getOrder();
        var customer = order.getUser();
        String customerEmail = customer == null ? order.getGuestEmail() : customer.getEmail();
        String customerName = customer == null || customer.getDisplayName().isBlank()
            ? customerEmail
            : customer.getDisplayName();
        ReturnRequestResponseDTO returnRequest = new ReturnRequestResponseDTO(
            orderReturn.getId(),
            order.getId(),
            orderReturn.getStatus(),
            orderReturn.getReason(),
            orderReturn.getRefundAmount(),
            orderReturn.getItems().stream()
                .map(item -> new ReturnItemResponseDTO(
                    item.getOrderItem().getId(),
                    item.getOrderItem().getProductNameSnapshot(),
                    item.getOrderItem().getSkuSnapshot(),
                    item.getQuantity()
                ))
                .toList(),
            orderReturn.getAdminNote(),
            orderReturn.getReturnCarrier(),
            orderReturn.getReturnTrackingNumber(),
            trackingLinks.url(orderReturn.getReturnCarrier(), orderReturn.getReturnTrackingNumber()),
            orderReturn.getRequestedAt(),
            orderReturn.getReviewedAt(),
            orderReturn.getReceivedAt(),
            orderReturn.getCompletedAt()
        );
        Instant slaDueAt = slaDueAt(orderReturn);
        return new AdminReturnQueueItemDTO(
            order.getId(),
            order.getOrderNumber(),
            order.getCurrency(),
            customerName,
            customerEmail,
            returnRequest,
            slaDueAt,
            slaDueAt != null && !slaDueAt.isAfter(now)
        );
    }

    private Instant slaDueAt(OrderReturn orderReturn) {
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
}
