package com.example.commerce.service;

import com.example.commerce.dto.CartItemRequestDTO;
import com.example.commerce.dto.CartItemResponseDTO;
import com.example.commerce.dto.CartResponseDTO;
import com.example.commerce.dto.CheckoutQuoteDTO;
import com.example.commerce.dto.CouponCodeRequestDTO;
import com.example.commerce.dto.CouponQuoteDTO;
import com.example.commerce.dto.CreateOrderRequestDTO;
import com.example.commerce.dto.OrderItemRequestDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.entity.CartItem;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.User;
import com.example.commerce.exception.CartEmptyException;
import com.example.commerce.exception.InsufficientStockException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.CartItemRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class CartService {

    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final OrderService orderService;
    private final CouponService couponService;
    private final AbandonedCartReminderService abandonedCartReminders;
    private final OrderRepository orderRepository;
    private final EntityManager entityManager;

    public CartService(
        CartItemRepository cartItemRepository,
        ProductRepository productRepository,
        UserRepository userRepository,
        OrderService orderService,
        CouponService couponService,
        AbandonedCartReminderService abandonedCartReminders,
        OrderRepository orderRepository,
        EntityManager entityManager
    ) {
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.orderService = orderService;
        this.couponService = couponService;
        this.abandonedCartReminders = abandonedCartReminders;
        this.orderRepository = orderRepository;
        this.entityManager = entityManager;
    }

    public CartResponseDTO getCart(Authentication auth) {
        User user = resolveUser(auth);
        return toResponse(cartItemRepository.findAllByUserIdOrderById(user.getId()));
    }

    @Transactional
    public CartResponseDTO addItem(Authentication auth, Long productId, CartItemRequestDTO request) {
        User user = resolveUserForUpdate(auth);
        Product product = findProductOrThrow(productId);
        CartItem item = cartItemRepository.findByUserIdAndProductId(user.getId(), productId)
            .orElseGet(() -> {
                CartItem newItem = new CartItem();
                newItem.setUser(user);
                newItem.setProduct(product);
                newItem.setQuantity(0);
                return newItem;
            });

        long newQuantity = (long) item.getQuantity() + request.quantity();
        validateStock(product, newQuantity);
        item.setQuantity((int) newQuantity);
        cartItemRepository.save(item);
        abandonedCartReminders.recordCartChange(user);
        return getCart(auth);
    }

    @Transactional
    public CartResponseDTO updateItem(Authentication auth, Long productId, CartItemRequestDTO request) {
        User user = resolveUserForUpdate(auth);
        CartItem item = cartItemRepository.findByUserIdAndProductId(user.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException("Cart item not found for product id: " + productId));
        validateStock(item.getProduct(), request.quantity());
        item.setQuantity(request.quantity());
        abandonedCartReminders.recordCartChange(user);
        return getCart(auth);
    }

    @Transactional
    public void removeItem(Authentication auth, Long productId) {
        User user = resolveUserForUpdate(auth);
        if (cartItemRepository.deleteByUserIdAndProductId(user.getId(), productId) > 0) {
            abandonedCartReminders.recordCartChange(user);
        }
    }

    @Transactional
    public void clearCart(Authentication auth) {
        User user = resolveUserForUpdate(auth);
        if (cartItemRepository.existsByUserId(user.getId())) {
            cartItemRepository.deleteAllByUserId(user.getId());
            abandonedCartReminders.recordCartChange(user);
        }
    }

    @Transactional
    public CouponQuoteDTO previewCoupon(Authentication auth, CouponCodeRequestDTO request) {
        CartResponseDTO cart = getCart(auth);
        if (cart.items().isEmpty()) {
            throw new CartEmptyException("Cannot apply a coupon to an empty cart");
        }
        return couponService.preview(request.code(), cart.subtotal());
    }

    public CheckoutQuoteDTO quoteCheckout(
        Authentication auth,
        Long shippingAddressId,
        String couponCode,
        String shippingOptionCode
    ) {
        User user = resolveUser(auth);
        List<CartItem> cartItems = cartItemRepository.findAllByUserIdOrderById(user.getId());
        if (cartItems.isEmpty()) {
            throw new CartEmptyException("Cannot quote an empty cart");
        }
        List<OrderItemRequestDTO> orderItems = cartItems.stream()
            .map(item -> new OrderItemRequestDTO(item.getProduct().getId(), item.getQuantity()))
            .toList();
        return orderService.quoteCheckout(auth, orderItems, shippingAddressId, couponCode, shippingOptionCode);
    }

    @Transactional
    public OrderResponseDTO checkout(
        Authentication auth,
        String idempotencyKey,
        Long shippingAddressId,
        String couponCode,
        String shippingOptionCode,
        BigDecimal quotedTotalAmount,
        String quotedCurrency,
        List<String> giftReservationTokens
    ) {
        User user = resolveUserForUpdate(auth);
        var existingOrder = orderService.findOrderByIdempotencyKey(auth, idempotencyKey);
        if (existingOrder.isPresent()) {
            return existingOrder.get();
        }

        List<CartItem> cartItems = cartItemRepository.findAllByUserIdOrderById(user.getId());

        if (cartItems.isEmpty()) {
            throw new CartEmptyException("Cannot checkout an empty cart");
        }

        List<OrderItemRequestDTO> orderItems = cartItems.stream()
            .map(item -> new OrderItemRequestDTO(item.getProduct().getId(), item.getQuantity()))
            .toList();
        OrderResponseDTO order = orderService.createOrder(
            auth,
            idempotencyKey,
            new CreateOrderRequestDTO(orderItems, shippingAddressId, couponCode, shippingOptionCode,
                quotedTotalAmount, quotedCurrency, giftReservationTokens)
        );
        cartItemRepository.deleteAllByUserId(user.getId());
        abandonedCartReminders.recordCartChange(user);
        return order;
    }

    public BuyAgainPreview previewBuyAgain(Authentication auth, Long orderId) {
        User user = resolveUser(auth);
        var order = ownedOrder(user, orderId);
        Map<Long, Integer> quantities = cartItemRepository.findAllByUserIdOrderById(user.getId()).stream()
            .collect(Collectors.toMap(item -> item.getProduct().getId(), CartItem::getQuantity));
        var items = order.getItems().stream().map(item -> {
            Product product = item.getProduct();
            int inCart = quantities.getOrDefault(product.getId(), 0);
            return new BuyAgainItem(item.getId(), product.getId(), item.getProductNameSnapshot(),
                item.getSkuSnapshot(), item.getVariantSizeSnapshot(), item.getVariantColorSnapshot(),
                item.getQuantity(), item.getUnitPriceSnapshot(), product.getPrice(), product.getStockQuantity(),
                inCart, (long) inCart + item.getQuantity() <= product.getStockQuantity());
        }).toList();
        return new BuyAgainPreview(order.getCurrency(), user.getCartVersion(), items);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CartResponseDTO buyAgain(Authentication auth, Long orderId, BuyAgainRequest request) {
        User user = resolveUserForUpdate(auth);
        var order = ownedOrder(user, orderId);
        if (user.getCartVersion() != request.cartVersion()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cart changed. Review the order again.");
        }
        Map<Long, com.example.commerce.entity.OrderItem> items = order.getItems().stream()
            .collect(Collectors.toMap(com.example.commerce.entity.OrderItem::getId, item -> item));
        var seen = new HashSet<Long>();
        var additions = new ArrayList<BuyAgainSelection>(request.items());
        if (additions.stream().anyMatch(item -> !seen.add(item.orderItemId()) || !items.containsKey(item.orderItemId()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order items.");
        }
        additions.sort(java.util.Comparator.comparing(item -> items.get(item.orderItemId()).getProduct().getId()));
        var updates = new java.util.LinkedHashMap<Long, CartItem>();
        for (var selection : additions) {
            var original = items.get(selection.orderItemId());
            Product product = productRepository.findByIdForUpdate(original.getProduct().getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Product is unavailable."));
            entityManager.refresh(product, LockModeType.PESSIMISTIC_WRITE);
            if (product.getPrice().compareTo(selection.currentPrice()) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Price changed. Review the order again.");
            }
            CartItem cartItem = updates.computeIfAbsent(product.getId(), id ->
                cartItemRepository.findByUserIdAndProductId(user.getId(), id).map(existing -> {
                    CartItem copy = new CartItem();
                    copy.setUser(user);
                    copy.setProduct(product);
                    copy.setQuantity(existing.getQuantity());
                    return copy;
                }).orElseGet(() -> {
                    CartItem created = new CartItem();
                    created.setUser(user);
                    created.setProduct(product);
                    return created;
                }));
            long quantity = (long) cartItem.getQuantity() + original.getQuantity();
            validateStock(product, quantity);
            cartItem.setQuantity((int) quantity);
        }
        for (CartItem update : updates.values()) {
            CartItem cartItem = cartItemRepository.findByUserIdAndProductId(user.getId(), update.getProduct().getId())
                .orElse(update);
            cartItem.setQuantity(update.getQuantity());
            cartItemRepository.save(cartItem);
        }
        abandonedCartReminders.recordCartChange(user);
        return getCart(auth);
    }

    private com.example.commerce.entity.Order ownedOrder(User user, Long orderId) {
        var order = orderRepository.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        if (order.getUser() == null || !order.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You do not have access to this order.");
        }
        return order;
    }

    public record BuyAgainItem(Long orderItemId, Long productId, String name, String sku, String size,
        String color, int quantity, BigDecimal originalPrice, BigDecimal currentPrice, int availableStock,
        int inCart, boolean available) {}
    public record BuyAgainPreview(String originalCurrency, long cartVersion, List<BuyAgainItem> items) {}
    public record BuyAgainSelection(@jakarta.validation.constraints.NotNull Long orderItemId,
        @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.DecimalMin("0.0") BigDecimal currentPrice) {}
    public record BuyAgainRequest(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.PositiveOrZero Long cartVersion,
        @jakarta.validation.constraints.NotEmpty
        List<@jakarta.validation.Valid @jakarta.validation.constraints.NotNull BuyAgainSelection> items) {}

    private Product findProductOrThrow(Long productId) {
        return productRepository.findById(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
    }

    private void validateStock(Product product, long quantity) {
        if (quantity > product.getStockQuantity()) {
            throw new InsufficientStockException(
                "Insufficient stock for SKU " + product.getSku()
                    + " (requested " + quantity + ", available " + product.getStockQuantity() + ")"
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

    private User resolveUserForUpdate(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        User locked = userRepository.findByEmailForUpdate(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
        entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
        return locked;
    }

    private CartResponseDTO toResponse(List<CartItem> cartItems) {
        List<CartItemResponseDTO> items = cartItems.stream()
            .map(item -> {
                Product product = item.getProduct();
                BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
                return new CartItemResponseDTO(
                    product.getId(),
                    product.getSku(),
                    product.getParentProduct() == null ? product.getName() : product.getParentProduct().getName(),
                    product.getPrice(),
                    product.getStockQuantity(),
                    item.getQuantity(),
                    lineTotal,
                    product.getVariantSize(),
                    product.getVariantColor()
                );
            })
            .toList();
        int totalItems = items.stream().mapToInt(CartItemResponseDTO::quantity).sum();
        BigDecimal subtotal = items.stream()
            .map(CartItemResponseDTO::lineTotal)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartResponseDTO(items, totalItems, subtotal);
    }
}