package com.example.commerce.service;

import com.example.commerce.dto.AdminFulfillmentQueueDTO;
import com.example.commerce.dto.AdminFulfillmentQueueDTO.FulfillmentItem;
import com.example.commerce.dto.AdminFulfillmentQueueDTO.FulfillmentOrder;
import com.example.commerce.dto.UpdatePackingItemDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderSearchSpecification;
import com.example.commerce.repository.PaymentRepository;
import java.util.Comparator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminFulfillmentService {
    private final OrderRepository orders;
    private final PaymentRepository payments;

    public AdminFulfillmentService(OrderRepository orders, PaymentRepository payments) {
        this.orders = orders;
        this.payments = payments;
    }

    @Transactional(readOnly = true)
    public AdminFulfillmentQueueDTO list(Pageable pageable, Authentication auth) {
        requireAdmin(auth);
        Page<Order> result = orders.findAll(
            OrderSearchSpecification.matching(null, "", OrderStatus.CONFIRMED, PaymentStatus.SUCCEEDED,
                false, null, null),
            pageable
        );
        return new AdminFulfillmentQueueDTO(
            result.getContent().stream().map(this::toResponse).toList(),
            result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages()
        );
    }

    @Transactional
    public FulfillmentOrder updateItem(
        Long orderId,
        Long itemId,
        UpdatePackingItemDTO request,
        Authentication auth
    ) {
        requireAdmin(auth);
        Order order = orders.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        if (order.getStatus() != OrderStatus.CONFIRMED
            || payments.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
                .map(payment -> payment.getStatus() != PaymentStatus.SUCCEEDED).orElse(true)) {
            throw new InvalidOrderStatusException("This order is no longer eligible for packing.");
        }
        OrderItem item = order.getItems().stream().filter(candidate -> candidate.getId().equals(itemId))
            .findFirst().orElseThrow(() -> new ResourceNotFoundException("Order item not found."));
        if (item.isPacked() != request.expectedPacked()) {
            throw new InvalidOrderStatusException("Packing checklist changed. Refresh and try again.");
        }
        item.setPacked(request.packed());
        return toResponse(order);
    }

    private FulfillmentOrder toResponse(Order order) {
        return new FulfillmentOrder(
            order.getId(), order.getOrderNumber(), order.getCreatedAt(), order.getShippingOptionCode(),
            order.getItems().stream().sorted(Comparator.comparing(OrderItem::getId))
                .map(item -> new FulfillmentItem(
                    item.getId(), item.getSkuSnapshot(), item.getProductNameSnapshot(),
                    item.getVariantSizeSnapshot(), item.getVariantColorSnapshot(), item.getQuantity(), item.isPacked()
                )).toList()
        );
    }

    private void requireAdmin(Authentication auth) {
        if (auth == null || auth.getAuthorities().stream()
            .noneMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) {
            throw new AccessDeniedException("Only administrators can manage fulfillment.");
        }
    }
}
