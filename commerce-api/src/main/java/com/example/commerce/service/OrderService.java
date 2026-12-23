package com.example.commerce.service;

import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.GuestCheckoutRequestDTO;
import com.example.commerce.config.StoreCurrency;
import com.example.commerce.dto.CheckoutQuoteDTO;
import com.example.commerce.dto.CouponQuoteDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderItemResponseDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.dto.OrderSearchFilter;
import com.example.commerce.dto.ShippingOptionQuoteDTO;
import com.example.commerce.dto.ReturnRequestResponseDTO;
import com.example.commerce.dto.ReturnItemResponseDTO;
import com.example.commerce.dto.ShippingAddressSnapshotDTO;
import com.example.commerce.dto.UpdateOrderStatusRequestDTO;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.InventoryMovementReason;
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
import com.example.commerce.exception.CheckoutPriceChangedException;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.OrderSearchSpecification;
import com.example.commerce.repository.OrderReturnRepository;
import com.example.commerce.repository.ProductReviewRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.ShippingAddressRepository;
import com.example.commerce.repository.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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
    private final InventoryMovementService movements;
    private final StoreCurrency currency;
    private final OrderActivityService activity;
    private final CarrierTrackingLinkService trackingLinks;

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
        TaxProvider taxProvider,
        InventoryMovementService movements,
        StoreCurrency currency,
        OrderActivityService activity,
        CarrierTrackingLinkService trackingLinks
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
        this.movements = movements;
        this.currency = currency;
        this.activity = activity;
        this.trackingLinks = trackingLinks;
    }

    public List<OrderResponseDTO> getAllOrders(Authentication auth) {
        User user = resolveUser(auth);
        List<Order> orders = isAdmin(auth)
            ? orderRepository.findAllByOrderByCreatedAtDesc()
            : orderRepository.findAllByUserIdOrderByCreatedAtDesc(user.getId());
        return mapOrders(orders);
    }

    public OrderSearchPage searchOrders(Authentication auth, OrderSearchFilter filter, int page, int size) {
        User user = resolveUser(auth);
        Page<Order> result = orderRepository.findAll(
            OrderSearchSpecification.matching(isAdmin(auth) ? null : user.getId(), filter.query(),
                filter.status(), filter.paymentStatus(), filter.noPayment(), filter.from(), filter.before()),
            PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new OrderSearchPage(mapOrders(result.getContent()), result.getNumber(), result.getSize(),
            result.getTotalElements(), result.getTotalPages());
    }

    public record OrderSearchPage(List<OrderResponseDTO> orders, int page, int size,
        long totalElements, int totalPages) {}

    private List<OrderResponseDTO> mapOrders(List<Order> orders) {
        Map<Long, PaymentStatus> paymentStatuses = latestPaymentStatuses(orders);
        Map<Long, List<OrderReturn>> returnRequests = returnRequestsByOrder(orders);
        Set<Long> reviewedOrderItemIds = reviewedOrderItemIds(orders);
        return orders.stream()
            .map(order -> toResponseDTO(
                order,
                paymentStatuses.get(order.getId()),
                returnRequests.getOrDefault(order.getId(), List.of()),
                reviewedOrderItemIds
            ))
            .toList();
    }

    public OrderResponseDTO getOrderById(Long id, Authentication auth) {
        User user = resolveUser(auth);
        Order order = orderRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        if (!isAdmin(auth) && (order.getUser() == null || !order.getUser().getId().equals(user.getId()))) {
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

    public CheckoutQuoteDTO quoteCheckout(
        Authentication auth,
        List<OrderItemRequestDTO> items,
        Long shippingAddressId,
        String couponCode,
        String shippingOptionCode
    ) {
        User user = resolveUser(auth);
        ShippingAddress address = findShippingAddress(shippingAddressId, user.getId());
        Map<Long, Integer> requestedQtyByProduct = mergeRequestedQuantities(items);
        if (requestedQtyByProduct.isEmpty()) {
            throw new com.example.commerce.exception.CartEmptyException("Cannot quote an empty cart");
        }

        BigDecimal subtotal = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : requestedQtyByProduct.entrySet()) {
            Product product = productRepository.findById(entry.getKey())
                .orElseThrow(() -> new ResourceNotFoundException(
                    "Product not found with id: " + entry.getKey()
                ));
            if (entry.getValue() > product.getStockQuantity()) {
                throw new InsufficientStockException(
                    "Insufficient stock for SKU " + product.getSku()
                        + " (requested " + entry.getValue() + ", available " + product.getStockQuantity() + ")"
                );
            }
            subtotal = subtotal.add(product.getPrice().multiply(BigDecimal.valueOf(entry.getValue())));
        }

        String selectedOption = shippingRateService.normalizeOptionCode(shippingOptionCode);
        CheckoutPricing pricing = calculatePricing(subtotal, address, couponCode, false, selectedOption);
        BigDecimal quoteSubtotal = subtotal;
        List<ShippingOptionQuoteDTO> options = shippingRateService
            .options(address.getCountry(), address.getRegion(), quoteSubtotal.subtract(pricing.discountAmount()).max(BigDecimal.ZERO))
            .stream()
            .map(option -> {
                CheckoutPricing optionPricing = option.code().equals(selectedOption)
                    ? pricing
                    : calculatePricing(quoteSubtotal, address, couponCode, false, option.code());
                return new ShippingOptionQuoteDTO(
                    option.code(),
                    option.label(),
                    optionPricing.shippingAmount(),
                    optionPricing.taxAmount(),
                    optionPricing.taxRate(),
                    optionPricing.totalAmount()
                );
            })
            .toList();
        return pricing.toDTO(selectedOption, options, currency.current());
    }

    public CheckoutQuoteDTO quoteGuestCheckout(GuestCheckoutRequestDTO request) {
        ShippingAddress address = ShippingAddress.fromRequest(request.shippingAddress());
        Map<Long, Integer> requestedQtyByProduct = mergeRequestedQuantities(request.items());
        if (requestedQtyByProduct.isEmpty()) {
            throw new com.example.commerce.exception.CartEmptyException("Cannot quote an empty cart");
        }
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : requestedQtyByProduct.entrySet()) {
            Product product = productRepository.findById(entry.getKey())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + entry.getKey()));
            if (entry.getValue() > product.getStockQuantity()) {
                throw new InsufficientStockException("Insufficient stock for SKU " + product.getSku()
                    + " (requested " + entry.getValue() + ", available " + product.getStockQuantity() + ")");
            }
            subtotal = subtotal.add(product.getPrice().multiply(BigDecimal.valueOf(entry.getValue())));
        }
        String selectedOption = shippingRateService.normalizeOptionCode(request.shippingOptionCode());
        CheckoutPricing pricing = calculatePricing(subtotal, address, request.couponCode(), false, selectedOption);
        BigDecimal quoteSubtotal = subtotal;
        List<ShippingOptionQuoteDTO> options = shippingRateService
            .options(address.getCountry(), address.getRegion(),
                quoteSubtotal.subtract(pricing.discountAmount()).max(BigDecimal.ZERO))
            .stream()
            .map(option -> {
                CheckoutPricing optionPricing = option.code().equals(selectedOption)
                    ? pricing
                    : calculatePricing(quoteSubtotal, address, request.couponCode(), false, option.code());
                return new ShippingOptionQuoteDTO(option.code(), option.label(), optionPricing.shippingAmount(),
                    optionPricing.taxAmount(), optionPricing.taxRate(), optionPricing.totalAmount());
            })
            .toList();
        return pricing.toDTO(selectedOption, options, currency.current());
    }

    @Transactional
    public OrderResponseDTO createOrder(
        Authentication auth,
        String idempotencyKey,
        CreateOrderRequestDTO request
    ) {
        User user = resolveUser(auth);
        ShippingAddress address = findShippingAddress(request.shippingAddressId(), user.getId());
        return createOrderFor(user, null, null, address, auth, idempotencyKey, request);
    }

    @Transactional
    public OrderResponseDTO createGuestOrder(
        GuestCheckoutRequestDTO request,
        String idempotencyKey,
        String accessTokenHash
    ) {
        var existing = orderRepository.findByGuestIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            if (existing.get().getGuestEmail() == null
                || !existing.get().getGuestEmail().equalsIgnoreCase(request.email().trim())) {
                throw new AccessDeniedException("This checkout key is already associated with another order.");
            }
            return toResponseDTO(existing.get());
        }
        return createOrderFor(null, request.email().trim().toLowerCase(java.util.Locale.ROOT),
            accessTokenHash, ShippingAddress.fromRequest(request.shippingAddress()), null, idempotencyKey,
            new CreateOrderRequestDTO(request.items(), null, request.couponCode(), request.shippingOptionCode(),
                request.quotedTotalAmount(), request.quotedCurrency()));
    }

    public OrderResponseDTO getGuestOrder(String accessTokenHash) {
        return orderRepository.findByGuestAccessTokenHash(accessTokenHash)
            .map(this::toResponseDTO)
            .orElseThrow(() -> new ResourceNotFoundException("Guest order not found."));
    }

    private OrderResponseDTO createOrderFor(
        User user,
        String guestEmail,
        String guestAccessTokenHash,
        ShippingAddress address,
        Authentication auth,
        String idempotencyKey,
        CreateOrderRequestDTO request
    ) {
        String normalizedKey = (idempotencyKey == null || idempotencyKey.isBlank())
            ? UUID.randomUUID().toString()
            : idempotencyKey.trim();

        if (user != null) {
            var existing = orderRepository.findByUserIdAndIdempotencyKey(user.getId(), normalizedKey);
            if (existing.isPresent()) return toResponseDTO(existing.get());
        }

        // Merge duplicate productIds in the same cart submission
        Map<Long, Integer> requestedQtyByProduct = mergeRequestedQuantities(request.items());

        Order order = new Order();
        order.setOrderNumber("ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        order.setIdempotencyKey(normalizedKey);
        order.setStatus(OrderStatus.CONFIRMED);
        order.setCurrency(currency.current());
        order.setUser(user);
        order.setGuestEmail(guestEmail);
        order.setGuestAccessTokenHash(guestAccessTokenHash);
        order.setGuestIdempotencyKey(user == null ? normalizedKey : null);
        order.setShippingAddress(new ShippingAddressSnapshot(address));

        Map<Long, Product> productsById = new LinkedHashMap<>();
        Map<Long, String> productNamesById = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Long productId : requestedQtyByProduct.keySet().stream().sorted().toList()) {
            int qty = requestedQtyByProduct.get(productId);
            Product product = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
            productsById.put(productId, product);
            productNamesById.put(productId, product.getParentProduct() == null
                ? product.getName() : product.getParentProduct().getName());
            total = total.add(product.getPrice().multiply(BigDecimal.valueOf(qty)));
        }

        String selectedOption = shippingRateService.normalizeOptionCode(request.shippingOptionCode());
        CheckoutPricing pricing = calculatePricing(total, address, request.couponCode(), true, selectedOption);
        if ((request.quotedTotalAmount() != null
            && request.quotedTotalAmount().compareTo(pricing.totalAmount()) != 0)
            || (request.quotedCurrency() != null && !request.quotedCurrency().equals(currency.current()))) {
            throw new CheckoutPriceChangedException(
                "Checkout pricing changed. Review the updated quote and place your order again."
            );
        }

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
            orderItem.setProductNameSnapshot(productNamesById.get(productId));
            orderItem.setVariantSizeSnapshot(product.getVariantSize());
            orderItem.setVariantColorSnapshot(product.getVariantColor());
            orderItem.setQuantity(qty);
            orderItem.setUnitPriceSnapshot(unitPrice);
            orderItem.setLineTotal(lineTotal);

            order.addItem(orderItem);
        }

        order.setSubtotalAmount(pricing.subtotalAmount());
        order.setDiscountAmount(pricing.discountAmount());
        order.setShippingAmount(pricing.shippingAmount());
        order.setShippingOptionCode(selectedOption);
        order.setTaxAmount(pricing.taxAmount());
        order.setTaxRate(pricing.taxRate());
        order.setCouponCodeSnapshot(pricing.couponCode());
        order.setTotalAmount(pricing.totalAmount());

        Order saved;
        try {
            saved = orderRepository.saveAndFlush(order);
        } catch (DataIntegrityViolationException ex) {
            if (user != null) {
                return orderRepository.findByUserIdAndIdempotencyKey(user.getId(), normalizedKey)
                    .map(this::toResponseDTO).orElseThrow(() -> ex);
            }
            var guestReplay = orderRepository.findByGuestIdempotencyKey(normalizedKey);
            if (guestReplay.isPresent()
                && guestReplay.get().getGuestEmail().equalsIgnoreCase(guestEmail)) {
                return toResponseDTO(guestReplay.get());
            }
            throw ex;
        }
        activity.record(saved, "ORDER", "CREATED", InventoryMovementService.actor(auth));
        for (var entry : requestedQtyByProduct.entrySet()) {
            Product product = productsById.get(entry.getKey());
            int before = product.getStockQuantity();
            movements.record(product.getId(), product.getSku(), productNamesById.get(product.getId()),
                before, before - entry.getValue(), InventoryMovementReason.ORDER_PLACED, saved,
                InventoryMovementService.actor(auth));
        }
        return toResponseDTO(saved);
    }

    private CheckoutPricing calculatePricing(
        BigDecimal subtotal,
        ShippingAddress address,
        String couponCode,
        boolean redeemCoupon,
        String shippingOptionCode
    ) {
        CouponQuoteDTO couponQuote = couponCode == null || couponCode.isBlank()
            ? null
            : (redeemCoupon
                ? couponService.redeem(couponCode, subtotal)
                : couponService.preview(couponCode, subtotal));
        BigDecimal discount = couponQuote == null ? BigDecimal.ZERO : couponQuote.discountAmount();
        BigDecimal discountedSubtotal = subtotal.subtract(discount).max(BigDecimal.ZERO);
        BigDecimal shipping = shippingRateService.calculate(
            address.getCountry(),
            address.getRegion(),
            discountedSubtotal,
            shippingOptionCode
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
        if (taxQuote == null || taxQuote.amount() == null || taxQuote.amount().signum() < 0
            || taxQuote.effectiveRate() == null || taxQuote.effectiveRate().signum() < 0) {
            throw new TaxProviderException("Tax service returned an invalid tax quote.", null);
        }
        BigDecimal tax = taxQuote.amount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal taxRate = taxQuote.effectiveRate().setScale(6, RoundingMode.HALF_UP);
        return new CheckoutPricing(
            subtotal.setScale(2, RoundingMode.HALF_UP),
            discount.setScale(2, RoundingMode.HALF_UP),
            shipping,
            tax,
            taxRate,
            couponQuote == null ? null : couponQuote.code(),
            discountedSubtotal.add(shipping).add(tax).setScale(2, RoundingMode.HALF_UP),
            shippingOptionCode
        );
    }

    private ShippingAddress findShippingAddress(Long addressId, Long userId) {
        return addressRepository.findByIdAndUserId(addressId, userId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Shipping address not found with id: " + addressId
            ));
    }

    private Map<Long, Integer> mergeRequestedQuantities(List<OrderItemRequestDTO> items) {
        Map<Long, Integer> requestedQtyByProduct = new LinkedHashMap<>();
        for (OrderItemRequestDTO item : items) {
            requestedQtyByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }
        return requestedQtyByProduct;
    }

    private record CheckoutPricing(
        BigDecimal subtotalAmount,
        BigDecimal discountAmount,
        BigDecimal shippingAmount,
        BigDecimal taxAmount,
        BigDecimal taxRate,
        String couponCode,
        BigDecimal totalAmount,
        String shippingOptionCode
    ) {
        CheckoutQuoteDTO toDTO(String selectedOption, List<ShippingOptionQuoteDTO> shippingOptions, String currency) {
            return new CheckoutQuoteDTO(
                subtotalAmount,
                discountAmount,
                shippingAmount,
                taxAmount,
                taxRate,
                couponCode,
                totalAmount,
                currency,
                selectedOption,
                shippingOptions
            );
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
            order.setEstimatedDeliveryAt(null);
        }
        order.setStatus(newStatus);

        Order savedOrder = orderRepository.save(order);
        activity.record(savedOrder, "ORDER", newStatus.name(), InventoryMovementService.actor(auth));
        notificationOutboxService.enqueueOrderStatus(savedOrder, newStatus);
        return toResponseDTO(savedOrder);
    }

    @Transactional
    public OrderResponseDTO cancelOrder(Long id, Authentication auth) {
        User user = resolveUser(auth);
        Order order = orderRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        if (!isAdmin(auth) && (order.getUser() == null || !order.getUser().getId().equals(user.getId()))) {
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
            cancellationFinalizer.cancelAndRestoreStock(order.getId(), InventoryMovementService.actor(auth));
        } else if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
            PaymentStatus refundStatus = paymentService.refundPayment(payment);
            if (refundStatus == PaymentStatus.REFUNDED) {
                cancellationFinalizer.cancelAndRestoreStock(order.getId(), InventoryMovementService.actor(auth));
            }
        } else if (payment.getStatus() == PaymentStatus.REFUNDED) {
            cancellationFinalizer.cancelAndRestoreStock(order.getId(), InventoryMovementService.actor(auth));
        } else if (payment.getStatus() == PaymentStatus.PARTIALLY_REFUNDED) {
            throw new InvalidOrderStatusException("A partially refunded order cannot be cancelled.");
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
            returnRequests(order.getId()),
            reviewedOrderItemIds(List.of(order))
        );
    }

    private OrderResponseDTO toResponseDTO(Order order, PaymentStatus paymentStatus) {
        return toResponseDTO(
            order,
            paymentStatus,
            returnRequests(order.getId()),
            reviewedOrderItemIds(List.of(order))
        );
    }

    private OrderResponseDTO toResponseDTO(
        Order order,
        PaymentStatus paymentStatus,
        List<OrderReturn> orderReturns,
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
                reviewedOrderItemIds.contains(i.getId()),
                i.getVariantSizeSnapshot(),
                i.getVariantColorSnapshot()
            ))
            .toList();

        return new OrderResponseDTO(
            order.getId(),
            order.getOrderNumber(),
            order.getUser() == null ? null : order.getIdempotencyKey(),
            order.getStatus(),
            paymentStatus,
            order.getCurrency(),
            order.getSubtotalAmount(),
            order.getDiscountAmount(),
            order.getShippingAmount(),
            order.getShippingOptionCode(),
            order.getTaxAmount(),
            order.getTaxRate(),
            order.getCouponCodeSnapshot(),
            order.getTotalAmount(),
            order.getCreatedAt(),
            order.getCarrier(),
            order.getTrackingNumber(),
            trackingLinks.url(order.getCarrier(), order.getTrackingNumber()),
            order.getEstimatedDeliveryAt(),
            order.getShippedAt(),
            order.getDeliveredAt(),
            items,
            order.getShippingAddress() == null
                ? null
                : new ShippingAddressSnapshotDTO(order.getShippingAddress()),
            orderReturns.isEmpty() ? null : toReturnResponse(orderReturns.getFirst()),
            orderReturns.stream().map(this::toReturnResponse).toList()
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
        for (Payment payment : paymentRepository.findLatestByOrderIds(orderIds)) {
            statuses.put(payment.getOrder().getId(), payment.getStatus());
        }
        return statuses;
    }

    private PaymentStatus latestPaymentStatus(Long orderId) {
        return paymentRepository.findFirstByOrderIdOrderByCreatedAtDescIdDesc(orderId)
            .map(Payment::getStatus)
            .orElse(null);
    }

    private Map<Long, List<OrderReturn>> returnRequestsByOrder(List<Order> orders) {
        if (orders.isEmpty()) return Map.of();

        List<Long> orderIds = orders.stream().map(Order::getId).toList();
        Map<Long, List<OrderReturn>> returnRequests = new HashMap<>();
        for (OrderReturn orderReturn : returnRepository.findByOrderIdInOrderByRequestedAtDesc(orderIds)) {
            returnRequests.computeIfAbsent(orderReturn.getOrder().getId(), key -> new java.util.ArrayList<>())
                .add(orderReturn);
        }
        return returnRequests;
    }

    private List<OrderReturn> returnRequests(Long orderId) {
        return returnRepository.findByOrderIdOrderByRequestedAtDesc(orderId);
    }

    private ReturnRequestResponseDTO toReturnResponse(OrderReturn orderReturn) {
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