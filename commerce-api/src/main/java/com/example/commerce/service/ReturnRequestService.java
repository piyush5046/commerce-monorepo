package com.example.commerce.service;

import com.example.commerce.dto.CreateReturnRequestDTO;
import com.example.commerce.dto.CreateReturnItemRequestDTO;
import com.example.commerce.dto.ReturnItemResponseDTO;
import com.example.commerce.dto.ReturnRequestResponseDTO;
import com.example.commerce.dto.UpdateReturnRequestDTO;
import com.example.commerce.dto.UpdateReturnExchangeRequestDTO;
import com.example.commerce.dto.UpdateReturnTrackingRequestDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderReturnItem;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.ReturnDecision;
import com.example.commerce.entity.ReturnStatus;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderReturnRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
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
    private final ProductRepository productRepository;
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
        ProductRepository productRepository,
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
        this.productRepository = productRepository;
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
        return requestReturn(order, request, InventoryMovementService.actor(auth));
    }

    @Transactional
    public ReturnRequestResponseDTO requestGuestReturn(String token, CreateReturnRequestDTO request) {
        return requestReturn(guestOrderForUpdate(token), request, "Guest");
    }

    private ReturnRequestResponseDTO requestReturn(Order order, CreateReturnRequestDTO request, String actor) {
        Long orderId = order.getId();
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
        if (payment.getStatus() == PaymentStatus.PENDING || payment.getStatus() == PaymentStatus.FAILED) {
            throw new InvalidOrderStatusException(
                "A successful payment is required before requesting a return."
            );
        }

        List<OrderReturn> existingReturns = returnRepository.findByOrderIdOrderByRequestedAtDesc(orderId);
        Map<OrderItem, Integer> selectedItems = selectItems(order, request.items());
        Map<Long, Integer> reservedQuantities = reservedQuantities(existingReturns);
        for (var selectedItem : selectedItems.entrySet()) {
            int remaining = selectedItem.getKey().getQuantity()
                - reservedQuantities.getOrDefault(selectedItem.getKey().getId(), 0);
            if (selectedItem.getValue() > remaining) {
                throw new InvalidOrderStatusException(
                    "Return quantity exceeds the quantity still available for this order item."
                );
            }
        }

        Product exchangeProduct = null;
        if (request.exchangeProductId() != null) {
            if (selectedItems.size() != 1) {
                throw new InvalidOrderStatusException("An exchange request must contain exactly one order item.");
            }
            var selectedItem = selectedItems.entrySet().iterator().next();
            exchangeProduct = validateExchangeProduct(
                selectedItem.getKey(),
                productRepository.findById(request.exchangeProductId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                        "Replacement product not found with id: " + request.exchangeProductId()
                    )),
                selectedItem.getValue()
            );
        }

        OrderReturn orderReturn = new OrderReturn();
        orderReturn.setOrder(order);
        orderReturn.setExchangeProduct(exchangeProduct);
        orderReturn.setReason(request.reason().trim());
        orderReturn.setStatus(ReturnStatus.REQUESTED);
        orderReturn.setRefundAmount(calculateRefundAmount(order, selectedItems, existingReturns, reservedQuantities));
        for (var selectedItem : selectedItems.entrySet()) {
            var returnItem = new OrderReturnItem();
            returnItem.setOrderItem(selectedItem.getKey());
            returnItem.setQuantity(selectedItem.getValue());
            orderReturn.addItem(returnItem);
        }
        OrderReturn savedReturn = returnRepository.save(orderReturn);
        activity.record(order, "RETURN", "REQUESTED", actor);
        notificationOutboxService.enqueueReturnStatus(savedReturn);
        return toResponse(savedReturn);
    }

    @Transactional
    public ReturnRequestResponseDTO updateReturn(
        Long orderId,
        UpdateReturnRequestDTO request,
        Authentication auth
    ) {
        requireAdmin(auth, "Only administrators can update return requests");
        return updateReturn(orderId, resolveLegacyReturn(orderId), request, auth);
    }

    @Transactional
    public ReturnRequestResponseDTO updateReturn(
        Long orderId,
        Long returnId,
        UpdateReturnRequestDTO request,
        Authentication auth
    ) {
        requireAdmin(auth, "Only administrators can update return requests");
        return updateReturn(orderId, findReturn(orderId, returnId), request, auth);
    }

    private ReturnRequestResponseDTO updateReturn(
        Long orderId,
        OrderReturn orderReturn,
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
        requireAdmin(auth, "Only administrators can inspect returned orders");
        return receiveAndInspect(orderId, resolveLegacyReturn(orderId), auth);
    }

    @Transactional
    public ReturnRequestResponseDTO receiveAndInspect(Long orderId, Long returnId, Authentication auth) {
        requireAdmin(auth, "Only administrators can inspect returned orders");
        return receiveAndInspect(orderId, findReturn(orderId, returnId), auth);
    }

    private ReturnRequestResponseDTO receiveAndInspect(Long orderId, OrderReturn orderReturn, Authentication auth) {
        if (!isAdmin(auth)) {
            throw new AccessDeniedException("Only administrators can inspect returned orders");
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new InvalidOrderStatusException("Only returns for delivered orders can be inspected.");
        }
        if (orderReturn.getStatus() == ReturnStatus.REFUND_PENDING
            || orderReturn.getStatus() == ReturnStatus.REFUNDED
            || orderReturn.getStatus() == ReturnStatus.REFUND_FAILED
            || orderReturn.getStatus() == ReturnStatus.EXCHANGE_PENDING
            || orderReturn.getStatus() == ReturnStatus.EXCHANGED) {
            return toResponse(orderReturn);
        }
        if (orderReturn.getStatus() == ReturnStatus.IN_TRANSIT) {
            throw new InvalidOrderStatusException("Confirm receipt of the return before inspecting it.");
        }
        if (orderReturn.getStatus() != ReturnStatus.APPROVED
            && orderReturn.getStatus() != ReturnStatus.RECEIVED) {
            throw new InvalidOrderStatusException("Approve the return request before inspecting the item.");
        }

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
            .orElseThrow(() -> new InvalidOrderStatusException(
                "A successful payment is required before processing this return."
            ));
        if (payment.getStatus() == PaymentStatus.PENDING || payment.getStatus() == PaymentStatus.FAILED
            || orderReturn.getExchangeProduct() == null
                && payment.getStatus() == PaymentStatus.REFUNDED && orderReturn.getRefundAmount().signum() > 0) {
            throw new InvalidOrderStatusException(
                "A successful payment is required before refunding this return."
            );
        }

        if (orderReturn.getStatus() == ReturnStatus.APPROVED) {
            orderReturn.setStatus(ReturnStatus.RECEIVED);
            orderReturn.setReceivedAt(Instant.now());
            activity.record(order, "RETURN", "RECEIVED", InventoryMovementService.actor(auth));
            notificationOutboxService.enqueueReturnReceived(orderReturn);
        }
        List<OrderItem> restockItems = orderReturn.getItems().stream()
            .map(OrderReturnItem::getOrderItem)
            .toList();
        stockAlertService.lockProductsForRestock(
            restockItems,
            orderReturn.getExchangeProduct() == null ? null : orderReturn.getExchangeProduct().getId()
        );
        var items = orderReturn.getItems().stream()
            .map(item -> Map.entry(item.getOrderItem().getProduct().getId(), item.getQuantity()))
            .sorted(Map.Entry.comparingByKey()).toList();
        for (var item : items) {
            movements.restore(item.getKey(), item.getValue(), InventoryMovementReason.RETURN_RECEIVED, order,
                InventoryMovementService.actor(auth));
            stockAlertService.notifyBackInStock(item.getKey());
        }

        if (orderReturn.getExchangeProduct() != null) {
            OrderReturnItem returnItem = orderReturn.getItems().getFirst();
            Product replacement = productRepository.findByIdForUpdate(orderReturn.getExchangeProduct().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Replacement product not found."));
            validateExchangeProduct(returnItem.getOrderItem(), replacement, returnItem.getQuantity());
            int previousStock = replacement.getStockQuantity();
            if (previousStock < returnItem.getQuantity()) {
                throw new InvalidOrderStatusException(
                    "The replacement variant is no longer available. Choose another variant or refund instead."
                );
            }
            replacement.setStockQuantity(previousStock - returnItem.getQuantity());
            productRepository.flush();
            movements.record(
                replacement,
                previousStock,
                InventoryMovementReason.RETURN_EXCHANGE,
                order,
                InventoryMovementService.actor(auth)
            );
            orderReturn.setStatus(ReturnStatus.EXCHANGE_PENDING);
            activity.record(order, "RETURN", "EXCHANGE_PENDING", InventoryMovementService.actor(auth));
            notificationOutboxService.enqueueReturnStatus(orderReturn);
            return toResponse(returnRepository.save(orderReturn));
        }

        PaymentStatus refundStatus = orderReturn.getRefundAmount().signum() == 0
            ? PaymentStatus.REFUNDED
            : paymentService.refundPayment(payment, orderReturn.getRefundAmount(), orderReturn);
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
    public ReturnRequestResponseDTO updateExchangeProduct(
        Long orderId,
        Long returnId,
        UpdateReturnExchangeRequestDTO request,
        Authentication auth
    ) {
        requireAdmin(auth, "Only administrators can change an exchange replacement");
        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new InvalidOrderStatusException("Only returns for delivered orders can be processed.");
        }
        OrderReturn orderReturn = findReturn(orderId, returnId);
        if (orderReturn.getStatus() != ReturnStatus.RECEIVED || orderReturn.getExchangeProduct() == null) {
            throw new InvalidOrderStatusException("Only received exchange requests can change replacement variants.");
        }

        OrderReturnItem returnItem = orderReturn.getItems().getFirst();
        Product replacement = productRepository.findByIdForUpdate(request.productId())
            .orElseThrow(() -> new ResourceNotFoundException(
                "Replacement product not found with id: " + request.productId()
            ));
        validateExchangeProduct(returnItem.getOrderItem(), replacement, returnItem.getQuantity());
        orderReturn.setExchangeProduct(replacement);
        return toResponse(returnRepository.save(orderReturn));
    }

    @Transactional
    public ReturnRequestResponseDTO refundExchangeInstead(Long orderId, Long returnId, Authentication auth) {
        requireAdmin(auth, "Only administrators can refund exchange requests");
        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new InvalidOrderStatusException("Only returns for delivered orders can be processed.");
        }
        OrderReturn orderReturn = findReturn(orderId, returnId);
        if (orderReturn.getStatus() != ReturnStatus.RECEIVED || orderReturn.getExchangeProduct() == null) {
            throw new InvalidOrderStatusException("Only received exchange requests can be converted to a refund.");
        }
        orderReturn.setExchangeProduct(null);
        String note = "Exchange converted to a refund because no eligible replacement was available.";
        orderReturn.setAdminNote(appendAdminNote(orderReturn.getAdminNote(), note));
        return receiveAndInspect(orderId, orderReturn, auth);
    }

    @Transactional
    public ReturnRequestResponseDTO shipExchange(
        Long orderId,
        Long returnId,
        UpdateReturnTrackingRequestDTO request,
        Authentication auth
    ) {
        requireAdmin(auth, "Only administrators can ship replacement items");
        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new InvalidOrderStatusException("Only exchanges for delivered orders can be shipped.");
        }
        OrderReturn orderReturn = findReturn(orderId, returnId);
        String carrier = request.carrier().trim();
        String trackingNumber = request.trackingNumber().trim();
        if (orderReturn.getStatus() == ReturnStatus.EXCHANGED
            && carrier.equalsIgnoreCase(orderReturn.getExchangeCarrier())
            && trackingNumber.equalsIgnoreCase(orderReturn.getExchangeTrackingNumber())) {
            return toResponse(orderReturn);
        }
        if (orderReturn.getStatus() != ReturnStatus.EXCHANGE_PENDING || orderReturn.getExchangeProduct() == null) {
            throw new InvalidOrderStatusException("Inspect the return before shipping its replacement.");
        }
        orderReturn.setExchangeCarrier(carrier);
        orderReturn.setExchangeTrackingNumber(trackingNumber);
        orderReturn.setStatus(ReturnStatus.EXCHANGED);
        orderReturn.setExchangedAt(Instant.now());
        orderReturn.setCompletedAt(orderReturn.getExchangedAt());
        OrderReturn savedReturn = returnRepository.save(orderReturn);
        activity.record(order, "RETURN", "EXCHANGED", InventoryMovementService.actor(auth));
        notificationOutboxService.enqueueReturnExchangeShipped(savedReturn);
        return toResponse(savedReturn);
    }

    @Transactional
    public ReturnRequestResponseDTO updateTracking(
        Long orderId,
        UpdateReturnTrackingRequestDTO request,
        Authentication auth
    ) {
        requireAdmin(auth, "Only administrators can update return tracking");
        return updateTracking(orderId, resolveLegacyReturn(orderId), request, auth);
    }

    @Transactional
    public ReturnRequestResponseDTO updateTracking(
        Long orderId,
        Long returnId,
        UpdateReturnTrackingRequestDTO request,
        Authentication auth
    ) {
        requireAdmin(auth, "Only administrators can update return tracking");
        return updateTracking(orderId, findReturn(orderId, returnId), request, auth);
    }

    @Transactional
    public ReturnRequestResponseDTO submitCustomerTracking(
        Long orderId,
        Long returnId,
        UpdateReturnTrackingRequestDTO request,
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
        return submitCustomerTracking(order, returnId, request, InventoryMovementService.actor(auth));
    }

    @Transactional
    public ReturnRequestResponseDTO submitGuestTracking(
        String token,
        Long returnId,
        UpdateReturnTrackingRequestDTO request
    ) {
        return submitCustomerTracking(guestOrderForUpdate(token), returnId, request, "Guest");
    }

    private Order guestOrderForUpdate(String token) {
        if (token == null || !token.matches("[0-9a-fA-F-]{36}")) {
            throw new ResourceNotFoundException("Guest order not found.");
        }
        Order order = orderRepository.findGuestOrderForClaim(GuestOrderService.hash(token))
            .orElseThrow(() -> new ResourceNotFoundException("Guest order not found."));
        if (order.getUser() != null || order.getGuestAccessTokenHash() == null) {
            throw new ResourceNotFoundException("Guest order not found.");
        }
        return order;
    }

    private ReturnRequestResponseDTO submitCustomerTracking(
        Order order,
        Long returnId,
        UpdateReturnTrackingRequestDTO request,
        String actor
    ) {
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new InvalidOrderStatusException("Return tracking can only be submitted for delivered orders.");
        }

        OrderReturn orderReturn = findReturn(order.getId(), returnId);
        ReturnStatus previousStatus = orderReturn.getStatus();
        if (previousStatus != ReturnStatus.APPROVED && previousStatus != ReturnStatus.IN_TRANSIT) {
            throw new InvalidOrderStatusException("Return tracking can only be submitted for approved returns.");
        }

        String carrier = request.carrier().trim();
        String trackingNumber = request.trackingNumber().trim();
        if (previousStatus == ReturnStatus.IN_TRANSIT
            && carrier.equalsIgnoreCase(orderReturn.getReturnCarrier())
            && trackingNumber.equalsIgnoreCase(orderReturn.getReturnTrackingNumber())) {
            return toResponse(orderReturn);
        }

        orderReturn.setReturnCarrier(carrier);
        orderReturn.setReturnTrackingNumber(trackingNumber);
        boolean firstSubmission = previousStatus == ReturnStatus.APPROVED;
        if (firstSubmission) {
            orderReturn.setStatus(ReturnStatus.IN_TRANSIT);
            orderReturn.setInTransitAt(Instant.now());
        }
        OrderReturn savedReturn = returnRepository.save(orderReturn);
        activity.record(order, "RETURN", firstSubmission ? "IN_TRANSIT" : "TRACKING_UPDATED", actor);
        if (firstSubmission) {
            notificationOutboxService.enqueueReturnStatus(savedReturn);
        } else {
            notificationOutboxService.enqueueReturnTrackingUpdate(savedReturn);
        }
        return toResponse(savedReturn);
    }

    @Transactional
    public ReturnRequestResponseDTO confirmReturnReceived(
        Long orderId,
        Long returnId,
        Authentication auth
    ) {
        requireAdmin(auth, "Only administrators can confirm return receipt");
        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new InvalidOrderStatusException("Only returns for delivered orders can be received.");
        }

        OrderReturn orderReturn = findReturn(orderId, returnId);
        if (orderReturn.getStatus() == ReturnStatus.RECEIVED
            || orderReturn.getStatus() == ReturnStatus.REFUND_PENDING
            || orderReturn.getStatus() == ReturnStatus.REFUNDED
            || orderReturn.getStatus() == ReturnStatus.REFUND_FAILED
            || orderReturn.getStatus() == ReturnStatus.EXCHANGE_PENDING
            || orderReturn.getStatus() == ReturnStatus.EXCHANGED) {
            return toResponse(orderReturn);
        }
        if (orderReturn.getStatus() != ReturnStatus.APPROVED
            && orderReturn.getStatus() != ReturnStatus.IN_TRANSIT) {
            throw new InvalidOrderStatusException("Approve the return before confirming receipt.");
        }
        if (orderReturn.getStatus() == ReturnStatus.IN_TRANSIT
            && (orderReturn.getReturnCarrier() == null || orderReturn.getReturnTrackingNumber() == null)) {
            throw new InvalidOrderStatusException("Return tracking details are required before confirming receipt.");
        }

        orderReturn.setStatus(ReturnStatus.RECEIVED);
        orderReturn.setReceivedAt(Instant.now());
        OrderReturn savedReturn = returnRepository.save(orderReturn);
        activity.record(order, "RETURN", "RECEIVED", InventoryMovementService.actor(auth));
        notificationOutboxService.enqueueReturnReceived(savedReturn);
        return toResponse(savedReturn);
    }

    private ReturnRequestResponseDTO updateTracking(
        Long orderId,
        OrderReturn orderReturn,
        UpdateReturnTrackingRequestDTO request,
        Authentication auth
    ) {
        if (!isAdmin(auth)) {
            throw new AccessDeniedException("Only administrators can update return tracking");
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (order.getStatus() != OrderStatus.DELIVERED
            || (orderReturn.getStatus() != ReturnStatus.APPROVED
                && orderReturn.getStatus() != ReturnStatus.IN_TRANSIT)) {
            throw new InvalidOrderStatusException("Return tracking can only be updated before receipt.");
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

    private Map<Long, Integer> reservedQuantities(List<OrderReturn> existingReturns) {
        Map<Long, Integer> reserved = new HashMap<>();
        for (OrderReturn existing : existingReturns) {
            if (existing.getStatus() == ReturnStatus.REJECTED) continue;
            for (OrderReturnItem item : existing.getItems()) {
                reserved.merge(item.getOrderItem().getId(), item.getQuantity(), Integer::sum);
            }
        }
        return reserved;
    }

    private BigDecimal calculateRefundAmount(
        Order order,
        Map<OrderItem, Integer> selectedItems,
        List<OrderReturn> existingReturns,
        Map<Long, Integer> reservedQuantities
    ) {
        BigDecimal alreadyAllocated = existingReturns.stream()
            .filter(existing -> existing.getStatus() != ReturnStatus.REJECTED
                && existing.getExchangeProduct() == null)
            .map(OrderReturn::getRefundAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remainingRefund = order.getTotalAmount().subtract(alreadyAllocated).max(BigDecimal.ZERO);
        boolean allRemainingItems = order.getItems().stream().allMatch(item ->
            selectedItems.getOrDefault(item, 0)
                == item.getQuantity() - reservedQuantities.getOrDefault(item.getId(), 0)
        );
        if (allRemainingItems) return remainingRefund;

        BigDecimal selectedSubtotal = selectedItems.entrySet().stream()
            .map(entry -> entry.getKey().getUnitPriceSnapshot()
                .multiply(BigDecimal.valueOf(entry.getValue())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal subtotal = order.getSubtotalAmount();
        if (subtotal.signum() == 0) return BigDecimal.ZERO;
        return order.getTotalAmount()
            .multiply(selectedSubtotal)
            .divide(subtotal, 2, RoundingMode.HALF_UP)
            .min(remainingRefund);
    }

    private OrderReturn resolveLegacyReturn(Long orderId) {
        List<OrderReturn> returns = returnRepository.findByOrderIdOrderByRequestedAtDesc(orderId);
        if (returns.isEmpty()) {
            throw new ResourceNotFoundException("Return request not found for order id: " + orderId);
        }
        if (returns.size() != 1) {
            throw new InvalidOrderStatusException(
                "A return id is required when an order has multiple return requests."
            );
        }
        return returns.get(0);
    }

    private OrderReturn findReturn(Long orderId, Long returnId) {
        return returnRepository.findByIdAndOrderId(returnId, orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Return request not found for order id: " + orderId));
    }

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
            .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }

    private void requireAdmin(Authentication auth, String message) {
        if (!isAdmin(auth)) throw new AccessDeniedException(message);
    }

    private ReturnRequestResponseDTO toResponse(OrderReturn orderReturn) {
        return ReturnRequestResponseMapper.toResponse(orderReturn, trackingLinks);
    }

    private Product validateExchangeProduct(OrderItem original, Product replacement, int quantity) {
        Product originalProduct = original.getProduct();
        Long originalFamilyId = familyId(originalProduct);
        Long replacementFamilyId = familyId(replacement);
        if (replacement.getId().equals(originalProduct.getId()) || !originalFamilyId.equals(replacementFamilyId)) {
            throw new InvalidOrderStatusException("Choose a different variant of the same product.");
        }
        if (replacement.getPrice().compareTo(original.getUnitPriceSnapshot()) != 0) {
            throw new InvalidOrderStatusException("Exchange variants must have the same price as the purchased item.");
        }
        if (replacement.getStockQuantity() < quantity) {
            throw new InvalidOrderStatusException("The selected exchange variant does not have enough stock.");
        }
        return replacement;
    }

    private Long familyId(Product product) {
        return product.getParentProduct() == null ? product.getId() : product.getParentProduct().getId();
    }

    private String appendAdminNote(String currentNote, String newNote) {
        if (currentNote == null || currentNote.isBlank()) return newNote;
        int maxExistingLength = 1000 - newNote.length() - 1;
        String existing = currentNote.trim();
        if (existing.length() > maxExistingLength) existing = existing.substring(0, maxExistingLength).trim();
        return existing.isEmpty() ? newNote : existing + "\n" + newNote;
    }
}
