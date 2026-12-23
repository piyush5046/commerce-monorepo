package com.example.commerce.service;

import com.example.commerce.dto.CreateReturnRequestDTO;
import com.example.commerce.dto.CreateReturnItemRequestDTO;
import com.example.commerce.dto.ReturnItemResponseDTO;
import com.example.commerce.dto.ReturnRequestResponseDTO;
import com.example.commerce.dto.UpdateReturnRequestDTO;
import com.example.commerce.dto.UpdateReturnTrackingRequestDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderReturnItem;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.ReturnDecision;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderReturnRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.UserRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ReturnRequestService {

    private final OrderRepository orderRepository;
    private final OrderReturnRepository returnRepository;
    private final PaymentRepository paymentRepository;
    private final UserRepository userRepository;
    private final PaymentService paymentService;
    private final NotificationOutboxService notificationOutboxService;
    private final CarrierTrackingLinkService trackingLinks;
    private final StockAlertService stockAlertService;
    private final InventoryMovementService movements;
    private final OrderActivityService activity;
    private final int returnWindowDays;

    public ReturnRequestService(
        OrderRepository orderRepository,
        OrderReturnRepository returnRepository,
        PaymentRepository paymentRepository,
        UserRepository userRepository,
        PaymentService paymentService,
        NotificationOutboxService notificationOutboxService,
        CarrierTrackingLinkService trackingLinks,
        StockAlertService stockAlertService,
        InventoryMovementService movements,
        OrderActivityService activity,
        @Value("${app.returns.window-days:8}") int returnWindowDays
    ) {
        if (returnWindowDays < 1) {
            throw new IllegalArgumentException("Return window must be at least one day.");
        }
        this.orderRepository = orderRepository;
        this.returnRepository = returnRepository;
        this.paymentRepository = paymentRepository;
        this.userRepository = userRepository;
        this.paymentService = paymentService;
        this.notificationOutboxService = notificationOutboxService;
        this.trackingLinks = trackingLinks;
        this.stockAlertService = stockAlertService;
        this.movements = movements;
        this.activity = activity;
        this.returnWindowDays = returnWindowDays;
    }

    @Transactional
    public ReturnRequestResponseDTO requestReturn(
        Long orderId,
        CreateReturnRequestDTO request,
        Authentication auth
    ) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        var user = userRepository.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (order.getUser() == null || !order.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You do not have access to this order");
        }
        if (order.getStatus() != OrderStatus.DELIVERED || order.getDeliveredAt() == null) {
            throw new InvalidOrderStatusException("Only delivered orders are eligible for return.");
        }
        if (Instant.now().isAfter(order.getDeliveredAt().plus(returnWindowDays, ChronoUnit.DAYS))) {
            throw new InvalidOrderStatusException("The return window for this order has expired.");
        }

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
            .orElseThrow(() -> new InvalidOrderStatusException(
                "A successful payment is required before requesting a return."
            ));
        if (payment.getStatus() != PaymentStatus.SUCCEEDED) {
            throw new InvalidOrderStatusException(
                "A successful payment is required before requesting a return."
            );
        }

        var existing = returnRepository.findByOrderId(orderId);
        if (existing.isPresent()) {
            if (existing.get().getStatus() == ReturnStatus.REQUESTED) {
                return toResponse(existing.get());
            }
            throw new InvalidOrderStatusException("A return request already exists for this order.");
        }

        OrderReturn orderReturn = new OrderReturn();
        orderReturn.setOrder(order);
        orderReturn.setReason(request.reason().trim());
        orderReturn.setStatus(ReturnStatus.REQUESTED);
        Map<OrderItem, Integer> selectedItems = selectItems(order, request.items());
        orderReturn.setRefundAmount(calculateRefundAmount(order, selectedItems));
        for (var selectedItem : selectedItems.entrySet()) {
            var returnItem = new OrderReturnItem();
            returnItem.setOrderItem(selectedItem.getKey());
            returnItem.setQuantity(selectedItem.getValue());
            orderReturn.addItem(returnItem);
        }
        OrderReturn savedReturn = returnRepository.save(orderReturn);
        activity.record(order, "RETURN", "REQUESTED", InventoryMovementService.actor(auth));
        notificationOutboxService.enqueueReturnStatus(savedReturn);
        return toResponse(savedReturn);
    }

    @Transactional
    public ReturnRequestResponseDTO updateReturn(
        Long orderId,
        UpdateReturnRequestDTO request,
        Authentication auth
    ) {
        if (!isAdmin(auth)) {
            throw new AccessDeniedException("Only administrators can update return requests");
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new InvalidOrderStatusException("Only returns for delivered orders can be processed.");
        }
        OrderReturn orderReturn = returnRepository.findByOrderId(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Return request not found for order id: " + orderId));

        if (request.adminNote() != null) {
            orderReturn.setAdminNote(request.adminNote().isBlank() ? null : request.adminNote().trim());
        }

        ReturnStatus previousStatus = orderReturn.getStatus();
        ReturnStatus decision = request.decision() == ReturnDecision.APPROVE
            ? ReturnStatus.APPROVED
            : ReturnStatus.REJECTED;
        review(orderReturn, decision);

        OrderReturn savedReturn = returnRepository.save(orderReturn);
        if (savedReturn.getStatus() != previousStatus) {
            activity.record(order, "RETURN", savedReturn.getStatus().name(), InventoryMovementService.actor(auth));
            notificationOutboxService.enqueueReturnStatus(savedReturn);
        }
        return toResponse(savedReturn);
    }

    @Transactional
    public ReturnRequestResponseDTO receiveAndInspect(Long orderId, Authentication auth) {
        if (!isAdmin(auth)) {
            throw new AccessDeniedException("Only administrators can inspect returned orders");
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new InvalidOrderStatusException("Only returns for delivered orders can be inspected.");
        }
        OrderReturn orderReturn = returnRepository.findByOrderId(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Return request not found for order id: " + orderId));
        if (orderReturn.getStatus() == ReturnStatus.REFUND_PENDING
            || orderReturn.getStatus() == ReturnStatus.REFUNDED
            || orderReturn.getStatus() == ReturnStatus.REFUND_FAILED) {
            return toResponse(orderReturn);
        }
        if (orderReturn.getStatus() != ReturnStatus.APPROVED) {
            throw new InvalidOrderStatusException("Approve the return request before inspecting the item.");
        }

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
            .orElseThrow(() -> new InvalidOrderStatusException(
                "A successful payment is required before refunding this return."
            ));
        if (payment.getStatus() != PaymentStatus.SUCCEEDED) {
            throw new InvalidOrderStatusException(
                "A successful payment is required before refunding this return."
            );
        }

        orderReturn.setReceivedAt(Instant.now());
        activity.record(order, "RETURN", "RECEIVED", InventoryMovementService.actor(auth));
        notificationOutboxService.enqueueReturnReceived(orderReturn);
        List<OrderItem> restockItems = orderReturn.getItems().stream()
            .map(OrderReturnItem::getOrderItem)
            .toList();
        stockAlertService.lockProductsForRestock(restockItems);
        var items = orderReturn.getItems().stream()
            .map(item -> Map.entry(item.getOrderItem().getProduct().getId(), item.getQuantity()))
            .sorted(Map.Entry.comparingByKey()).toList();
        for (var item : items) {
            movements.restore(item.getKey(), item.getValue(), InventoryMovementReason.RETURN_RECEIVED, order,
                InventoryMovementService.actor(auth));
            stockAlertService.notifyBackInStock(item.getKey());
        }

        PaymentStatus refundStatus = orderReturn.getRefundAmount().signum() == 0
            ? PaymentStatus.REFUNDED
            : paymentService.refundPayment(payment, orderReturn.getRefundAmount());
        orderReturn.setStatus(toReturnStatus(refundStatus));
        activity.record(order, "RETURN", orderReturn.getStatus().name(), InventoryMovementService.actor(auth));
        if (refundStatus == PaymentStatus.PARTIALLY_REFUNDED
            || refundStatus == PaymentStatus.REFUNDED
            || refundStatus == PaymentStatus.REFUND_FAILED) {
            orderReturn.setCompletedAt(Instant.now());
        }
        return toResponse(returnRepository.save(orderReturn));
    }

    @Transactional
    public ReturnRequestResponseDTO updateTracking(
        Long orderId,
        UpdateReturnTrackingRequestDTO request,
        Authentication auth
    ) {
        if (!isAdmin(auth)) {
            throw new AccessDeniedException("Only administrators can update return tracking");
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        OrderReturn orderReturn = returnRepository.findByOrderId(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Return request not found for order id: " + orderId));
        if (order.getStatus() != OrderStatus.DELIVERED || orderReturn.getStatus() != ReturnStatus.APPROVED) {
            throw new InvalidOrderStatusException("Return tracking can only be updated for approved returns.");
        }

        String carrier = request.carrier().trim();
        String trackingNumber = request.trackingNumber().trim();
        if (carrier.equalsIgnoreCase(orderReturn.getReturnCarrier())
            && trackingNumber.equalsIgnoreCase(orderReturn.getReturnTrackingNumber())) {
            return toResponse(orderReturn);
        }

        orderReturn.setReturnCarrier(carrier);
        orderReturn.setReturnTrackingNumber(trackingNumber);
        OrderReturn savedReturn = returnRepository.save(orderReturn);
        activity.record(order, "RETURN", "TRACKING_UPDATED", InventoryMovementService.actor(auth));
        notificationOutboxService.enqueueReturnTrackingUpdate(savedReturn);
        return toResponse(savedReturn);
    }

    private void review(OrderReturn orderReturn, ReturnStatus decision) {
        if (orderReturn.getStatus() == decision) return;
        if (orderReturn.getStatus() != ReturnStatus.REQUESTED) {
            throw new InvalidOrderStatusException("Only requested returns can be approved or rejected.");
        }
        orderReturn.setStatus(decision);
        orderReturn.setReviewedAt(Instant.now());
    }

    private ReturnStatus toReturnStatus(PaymentStatus paymentStatus) {
        return switch (paymentStatus) {
            case REFUND_PENDING -> ReturnStatus.REFUND_PENDING;
            case PARTIALLY_REFUNDED -> ReturnStatus.REFUNDED;
            case REFUNDED -> ReturnStatus.REFUNDED;
            case REFUND_FAILED -> ReturnStatus.REFUND_FAILED;
            default -> throw new InvalidOrderStatusException("Payment provider did not return a refund status.");
        };
    }

    private Map<OrderItem, Integer> selectItems(
        Order order,
        List<CreateReturnItemRequestDTO> requestedItems
    ) {
        Map<Long, OrderItem> orderItems = order.getItems().stream()
            .collect(Collectors.toMap(OrderItem::getId, Function.identity()));
        if (requestedItems == null) {
            Map<OrderItem, Integer> fullReturn = new LinkedHashMap<>();
            order.getItems().forEach(item -> fullReturn.put(item, item.getQuantity()));
            return fullReturn;
        }

        Map<OrderItem, Integer> selectedItems = new LinkedHashMap<>();
        Map<Long, Boolean> seen = new HashMap<>();
        for (var requestedItem : requestedItems) {
            if (seen.putIfAbsent(requestedItem.orderItemId(), true) != null) {
                throw new InvalidOrderStatusException("Each order item can only be selected once.");
            }
            OrderItem orderItem = orderItems.get(requestedItem.orderItemId());
            if (orderItem == null) {
                throw new InvalidOrderStatusException("Selected item does not belong to this order.");
            }
            if (requestedItem.quantity() > orderItem.getQuantity()) {
                throw new InvalidOrderStatusException("Return quantity cannot exceed the purchased quantity.");
            }
            selectedItems.put(orderItem, requestedItem.quantity());
        }
        return selectedItems;
    }

    private BigDecimal calculateRefundAmount(Order order, Map<OrderItem, Integer> selectedItems) {
        boolean fullReturn = selectedItems.size() == order.getItems().size()
            && selectedItems.entrySet().stream()
                .allMatch(entry -> entry.getValue() == entry.getKey().getQuantity());
        if (fullReturn) return order.getTotalAmount();

        BigDecimal selectedSubtotal = selectedItems.entrySet().stream()
            .map(entry -> entry.getKey().getUnitPriceSnapshot()
                .multiply(BigDecimal.valueOf(entry.getValue())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal subtotal = order.getSubtotalAmount();
        if (subtotal.signum() == 0) return BigDecimal.ZERO;
        return order.getTotalAmount()
            .multiply(selectedSubtotal)
            .divide(subtotal, 2, RoundingMode.HALF_UP);
    }

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
            .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }

    private ReturnRequestResponseDTO toResponse(OrderReturn orderReturn) {
        return new ReturnRequestResponseDTO(
            orderReturn.getId(),
            orderReturn.getOrder().getId(),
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
    }
}
