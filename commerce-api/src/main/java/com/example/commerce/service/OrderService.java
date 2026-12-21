package com.example.commerce.service;

import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.CouponQuoteDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderItemResponseDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.ReturnRequestResponseDTO;
import com.example.commerce.dto.ShippingAddressSnapshotDTO;
import com.example.commerce.dto.UpdateOrderStatusRequestDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.ShippingAddress;
import com.example.commerce.entity.ShippingAddressSnapshot;
import com.example.commerce.entity.User;
import com.example.commerce.exception.InsufficientStockException;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderReturnRepository;
import com.example.commerce.repository.ProductReviewRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.ShippingAddressRepository;
import com.example.commerce.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderReturnRepository returnRepository;
    private final ProductReviewRepository reviewRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final ShippingAddressRepository addressRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final OrderCancellationFinalizer cancellationFinalizer;
    private final NotificationOutboxService notificationOutboxService;
    private final CouponService couponService;
    private final ShippingRateService shippingRateService;
    private final TaxProvider taxProvider;

    public OrderService(
        OrderRepository orderRepository,
        OrderReturnRepository returnRepository,
        ProductReviewRepository reviewRepository,
        ProductRepository productRepository,
        UserRepository userRepository,
        ShippingAddressRepository addressRepository,
        PaymentRepository paymentRepository,
        PaymentService paymentService,
        OrderCancellationFinalizer cancellationFinalizer,
        NotificationOutboxService notificationOutboxService,
        CouponService couponService,
        ShippingRateService shippingRateService,
        TaxProvider taxProvider
    ) {
        this.orderRepository = orderRepository;
        this.returnRepository = returnRepository;
        this.reviewRepository = reviewRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.addressRepository = addressRepository;
        this.paymentRepository = paymentRepository;
        this.paymentService = paymentService;
        this.cancellationFinalizer = cancellationFinalizer;
        this.notificationOutboxService = notificationOutboxService;
        this.couponService = couponService;
        this.shippingRateService = shippingRateService;
        this.taxProvider = taxProvider;
    }

    public List<OrderResponseDTO> getAllOrders(Authentication auth) {
        User user = resolveUser(auth);
        List<Order> orders = isAdmin(auth)
            ? orderRepository.findAllByOrderByCreatedAtDesc()
            : orderRepository.findAllByUserIdOrderByCreatedAtDesc(user.getId());
        Map<Long, PaymentStatus> paymentStatuses = latestPaymentStatuses(orders);
        Map<Long, OrderReturn> returnRequests = latestReturnRequests(orders);
        Set<Long> reviewedOrderItemIds = reviewedOrderItemIds(orders);
        return orders.stream()
            .map(order -> toResponseDTO(
                order,
                paymentStatuses.get(order.getId()),
                returnRequests.get(order.getId()),
                reviewedOrderItemIds
            ))
            .toList();
    }

    public OrderResponseDTO getOrderById(Long id, Authentication auth) {
        User user = resolveUser(auth);
        Order order = orderRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        if (!isAdmin(auth) && !order.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You do not have access to this order");
        }
        return toResponseDTO(order);
    }

    public Optional<OrderResponseDTO> findOrderByIdempotencyKey(Authentication auth, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        User user = resolveUser(auth);
        return orderRepository.findByUserIdAndIdempotencyKey(user.getId(), idempotencyKey.trim())
            .map(this::toResponseDTO);
    }

    @Transactional
    public OrderResponseDTO createOrder(
        Authentication auth,
        String idempotencyKey,
        CreateOrderRequestDTO request
    ) {
        User user = resolveUser(auth);
        String normalizedKey = (idempotencyKey == null || idempotencyKey.isBlank())
            ? UUID.randomUUID().toString()
            : idempotencyKey.trim();

        var existing = orderRepository.findByUserIdAndIdempotencyKey(user.getId(), normalizedKey);
        if (existing.isPresent()) {
            return toResponseDTO(existing.get());
        }

        ShippingAddress address = addressRepository.findByIdAndUserId(
            request.shippingAddressId(),
            user.getId()
        ).orElseThrow(() -> new ResourceNotFoundException(
            "Shipping address not found with id: " + request.shippingAddressId()
        ));

        // Merge duplicate productIds in the same cart submission
        Map<Long, Integer> requestedQtyByProduct = new LinkedHashMap<>();
        for (OrderItemRequestDTO item : request.items()) {
            requestedQtyByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }

        Order order = new Order();
        order.setOrderNumber("ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        order.setIdempotencyKey(normalizedKey);
        order.setStatus(OrderStatus.CONFIRMED);
        order.setUser(user);
        order.setShippingAddress(new ShippingAddressSnapshot(address));

        Map<Long, Product> productsById = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : requestedQtyByProduct.entrySet()) {
            Long productId = entry.getKey();
            int qty = entry.getValue();
            Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
            productsById.put(productId, product);
            total = total.add(product.getPrice().multiply(BigDecimal.valueOf(qty)));
        }

        CouponQuoteDTO couponQuote = request.couponCode() == null || request.couponCode().isBlank()
            ? null
            : couponService.redeem(request.couponCode(), total);
        BigDecimal discount = couponQuote == null ? BigDecimal.ZERO : couponQuote.discountAmount();
        BigDecimal discountedSubtotal = total.subtract(discount).max(BigDecimal.ZERO);
        BigDecimal shipping = shippingRateService.calculate(
            address.getCountry(),
            address.getRegion(),
            discountedSubtotal
        );
        TaxProvider.TaxQuote taxQuote = taxProvider.calculate(new TaxProvider.TaxRequest(
            discountedSubtotal,
            shipping,
            address.getAddressLine1(),
            address.getCity(),
            address.getRegion(),
            address.getPostalCode(),
            address.getCountry()
        ));
        if (taxQuote.amount() == null || taxQuote.amount().signum() < 0
            || taxQuote.effectiveRate() == null || taxQuote.effectiveRate().signum() < 0) {
            throw new TaxProviderException("Tax service returned an invalid tax quote.", null);
        }
        BigDecimal tax = taxQuote.amount().setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal taxRate = taxQuote.effectiveRate().setScale(6, java.math.RoundingMode.HALF_UP);

        for (Map.Entry<Long, Integer> entry : requestedQtyByProduct.entrySet()) {
            Long productId = entry.getKey();
            int qty = entry.getValue();
            Product product = productsById.get(productId);
            int updatedRows = productRepository.decrementStockIfAvailable(productId, qty);
            if (updatedRows == 0) {
                throw new InsufficientStockException(
                    "Insufficient stock for SKU " + product.getSku() + " (requested " + qty + ")"
                );
            }

            BigDecimal unitPrice = product.getPrice();
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(qty));

            OrderItem orderItem = new OrderItem();
            orderItem.setProduct(product);
            orderItem.setSkuSnapshot(product.getSku());
            orderItem.setProductNameSnapshot(product.getName());
            orderItem.setQuantity(qty);
            orderItem.setUnitPriceSnapshot(unitPrice);
            orderItem.setLineTotal(lineTotal);

            order.addItem(orderItem);
        }

        order.setSubtotalAmount(total);
        order.setDiscountAmount(discount);
        order.setShippingAmount(shipping);
        order.setTaxAmount(tax);
        order.setTaxRate(taxRate);
        order.setCouponCodeSnapshot(couponQuote == null ? null : couponQuote.code());
        order.setTotalAmount(discountedSubtotal.add(shipping).add(tax));

        try {
            Order saved = orderRepository.saveAndFlush(order);
            return toResponseDTO(saved);
        } catch (DataIntegrityViolationException ex) {
            return orderRepository.findByUserIdAndIdempotencyKey(user.getId(), normalizedKey)
                .map(this::toResponseDTO)
                .orElseThrow(() -> ex);
        }
    }

    @Transactional
    public OrderResponseDTO updateOrderStatus(
        Long id,
        UpdateOrderStatusRequestDTO request,
        Authentication auth
    ) {
        if (!isAdmin(auth)) {
            throw new AccessDeniedException("Only administrators can update order status");
        }

        Order order = orderRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));

        OrderStatus newStatus = request.status();
        if (newStatus == OrderStatus.CANCELLED) {
            return cancelOrder(id, auth);
        }
        validateTransition(order.getStatus(), newStatus);

        if (newStatus == OrderStatus.SHIPPED) {
            requireSuccessfulPayment(order);
            if (request.carrier() == null || request.carrier().isBlank()
                || request.trackingNumber() == null || request.trackingNumber().isBlank()) {
                throw new InvalidOrderStatusException(
                    "Carrier and tracking number are required before shipping."
                );
            }
            order.setCarrier(request.carrier().trim());
            order.setTrackingNumber(request.trackingNumber().trim());
            order.setShippedAt(Instant.now());
        } else if (newStatus == OrderStatus.DELIVERED) {
            order.setDeliveredAt(Instant.now());
        }
        order.setStatus(newStatus);

        Order savedOrder = orderRepository.save(order);
        notificationOutboxService.enqueueOrderStatus(savedOrder, newStatus);
        return toResponseDTO(savedOrder);
    }

    @Transactional
    public OrderResponseDTO cancelOrder(Long id, Authentication auth) {
        User user = resolveUser(auth);
        Order order = orderRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        if (!isAdmin(auth) && !order.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You cannot cancel another user's order");
        }

        if (order.getStatus() == OrderStatus.CANCELLED) {
            return toResponseDTO(order);
        }

        if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CONFIRMED) {
            throw new InvalidOrderStatusException(
                "Only unshipped orders can be cancelled."
            );
        }

        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.getId())
            .orElse(null);
        if (payment == null || payment.getStatus() == PaymentStatus.FAILED) {
            cancellationFinalizer.cancelAndRestoreStock(order.getId());
        } else if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
            PaymentStatus refundStatus = paymentService.refundPayment(payment);
            if (refundStatus == PaymentStatus.REFUNDED) {
                cancellationFinalizer.cancelAndRestoreStock(order.getId());
            }
        } else if (payment.getStatus() == PaymentStatus.REFUNDED) {
            cancellationFinalizer.cancelAndRestoreStock(order.getId());
        } else if (payment.getStatus() == PaymentStatus.REFUND_PENDING) {
            return toResponseDTO(order);
        } else if (payment.getStatus() == PaymentStatus.PENDING) {
            throw new InvalidOrderStatusException(
                "Wait for the pending payment to resolve before cancelling this order."
            );
        } else if (payment.getStatus() == PaymentStatus.REFUND_FAILED) {
            throw new InvalidOrderStatusException(
                "The refund failed. Contact support before cancelling this order."
            );
        }
        return toResponseDTO(order);
    }

    private void validateTransition(OrderStatus current, OrderStatus target) {
        boolean valid = switch (current) {
            case PENDING -> target == OrderStatus.CONFIRMED;
            case CONFIRMED -> target == OrderStatus.SHIPPED;
            case SHIPPED -> target == OrderStatus.DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };

        if (!valid) {
            throw new InvalidOrderStatusException(
                "Invalid order status transition: " + current + " -> " + target
            );
        }
    }

    private void requireSuccessfulPayment(Order order) {
        Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.getId())
            .orElseThrow(() -> new InvalidOrderStatusException(
                "A successful payment is required before shipping this order."
            ));
        if (payment.getStatus() != PaymentStatus.SUCCEEDED) {
            throw new InvalidOrderStatusException(
                "A successful payment is required before shipping this order."
            );
        }
    }

    private User resolveUser(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return userRepository.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
            .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private OrderResponseDTO toResponseDTO(Order order) {
        return toResponseDTO(
            order,
            latestPaymentStatus(order.getId()),
            latestReturnRequest(order.getId()),
            reviewedOrderItemIds(List.of(order))
        );
    }

    private OrderResponseDTO toResponseDTO(Order order, PaymentStatus paymentStatus) {
        return toResponseDTO(
            order,
            paymentStatus,
            latestReturnRequest(order.getId()),
            reviewedOrderItemIds(List.of(order))
        );
    }

    private OrderResponseDTO toResponseDTO(
        Order order,
        PaymentStatus paymentStatus,
        OrderReturn orderReturn,
        Set<Long> reviewedOrderItemIds
    ) {
        List<OrderItemResponseDTO> items = order.getItems().stream()
            .map(i -> new OrderItemResponseDTO(
                i.getId(),
                i.getProduct().getId(),
                i.getSkuSnapshot(),
                i.getProductNameSnapshot(),
                i.getQuantity(),
                i.getUnitPriceSnapshot(),
                i.getLineTotal(),
                reviewedOrderItemIds.contains(i.getId())
            ))
            .toList();

        return new OrderResponseDTO(
            order.getId(),
            order.getOrderNumber(),
            order.getIdempotencyKey(),
            order.getStatus(),
            paymentStatus,
            order.getSubtotalAmount(),
            order.getDiscountAmount(),
            order.getShippingAmount(),
            order.getTaxAmount(),
            order.getTaxRate(),
            order.getCouponCodeSnapshot(),
            order.getTotalAmount(),
            order.getCreatedAt(),
            order.getCarrier(),
            order.getTrackingNumber(),
            order.getShippedAt(),
            order.getDeliveredAt(),
            items,
            order.getShippingAddress() == null
                ? null
                : new ShippingAddressSnapshotDTO(order.getShippingAddress()),
            orderReturn == null ? null : toReturnResponse(orderReturn)
        );
    }

    private Set<Long> reviewedOrderItemIds(List<Order> orders) {
        List<Long> orderItemIds = orders.stream()
            .flatMap(order -> order.getItems().stream())
            .map(OrderItem::getId)
            .filter(java.util.Objects::nonNull)
            .toList();
        if (orderItemIds.isEmpty()) return Set.of();
        return Set.copyOf(reviewRepository.findReviewedOrderItemIds(orderItemIds));
    }

    private Map<Long, PaymentStatus> latestPaymentStatuses(List<Order> orders) {
        if (orders.isEmpty()) return Map.of();

        List<Long> orderIds = orders.stream().map(Order::getId).toList();
        Map<Long, PaymentStatus> statuses = new HashMap<>();
        for (Payment payment : paymentRepository.findByOrderIdInOrderByCreatedAtDescIdDesc(orderIds)) {
            statuses.putIfAbsent(payment.getOrder().getId(), payment.getStatus());
        }
        return statuses;
    }

    private PaymentStatus latestPaymentStatus(Long orderId) {
        return paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
            .map(Payment::getStatus)
            .orElse(null);
    }

    private Map<Long, OrderReturn> latestReturnRequests(List<Order> orders) {
        if (orders.isEmpty()) return Map.of();

        List<Long> orderIds = orders.stream().map(Order::getId).toList();
        Map<Long, OrderReturn> returnRequests = new HashMap<>();
        for (OrderReturn orderReturn : returnRepository.findByOrderIdInOrderByRequestedAtDesc(orderIds)) {
            returnRequests.putIfAbsent(orderReturn.getOrder().getId(), orderReturn);
        }
        return returnRequests;
    }

    private OrderReturn latestReturnRequest(Long orderId) {
        return returnRepository.findByOrderId(orderId).orElse(null);
    }

    private ReturnRequestResponseDTO toReturnResponse(OrderReturn orderReturn) {
        return new ReturnRequestResponseDTO(
            orderReturn.getId(),
            orderReturn.getOrder().getId(),
            orderReturn.getStatus(),
            orderReturn.getReason(),
            orderReturn.getAdminNote(),
            orderReturn.getRequestedAt(),
            orderReturn.getReviewedAt(),
            orderReturn.getReceivedAt(),
            orderReturn.getCompletedAt()
        );
    }
}