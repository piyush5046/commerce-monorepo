package com.example.commerce.service;

import com.example.commerce.dto.AdminReturnQueueItemDTO;
import com.example.commerce.dto.AdminReturnQueuePageDTO;
import com.example.commerce.dto.ReturnItemResponseDTO;
import com.example.commerce.dto.ReturnRequestResponseDTO;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.repository.OrderReturnRepository;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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

    public AdminReturnQueueService(
        OrderReturnRepository returns,
        CarrierTrackingLinkService trackingLinks
    ) {
        this.returns = returns;
        this.trackingLinks = trackingLinks;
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

        return new AdminReturnQueuePageDTO(
            ids.stream().map(id -> {
                OrderReturn orderReturn = detailsById.get(id);
                if (orderReturn == null) {
                    throw new IllegalStateException("A return disappeared while loading the queue.");
                }
                return toResponse(orderReturn);
            }).toList(),
            counts,
            page.getNumber(),
            page.getSize(),
            page.getTotalElements(),
            page.getTotalPages()
        );
    }

    private AdminReturnQueueItemDTO toResponse(OrderReturn orderReturn) {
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
        return new AdminReturnQueueItemDTO(
            order.getId(),
            order.getOrderNumber(),
            order.getCurrency(),
            customerName,
            customerEmail,
            returnRequest
        );
    }
}
