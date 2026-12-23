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
import com.example.commerce.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CartService {

    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final OrderService orderService;
    private final CouponService couponService;
    private final AbandonedCartReminderService abandonedCartReminders;

    public CartService(
        CartItemRepository cartItemRepository,
        ProductRepository productRepository,
        UserRepository userRepository,
        OrderService orderService,
        CouponService couponService,
        AbandonedCartReminderService abandonedCartReminders
    ) {
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.orderService = orderService;
        this.couponService = couponService;
        this.abandonedCartReminders = abandonedCartReminders;
    }

    public CartResponseDTO getCart(Authentication auth) {
        User user = resolveUser(auth);
        return toResponse(cartItemRepository.findAllByUserIdOrderById(user.getId()));
    }

    @Transactional
    public CartResponseDTO addItem(Authentication auth, Long productId, CartItemRequestDTO request) {
        User user = resolveUser(auth);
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
        User user = resolveUser(auth);
        CartItem item = cartItemRepository.findByUserIdAndProductId(user.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException("Cart item not found for product id: " + productId));
        validateStock(item.getProduct(), request.quantity());
        item.setQuantity(request.quantity());
        abandonedCartReminders.recordCartChange(user);
        return getCart(auth);
    }

    @Transactional
    public void removeItem(Authentication auth, Long productId) {
        User user = resolveUser(auth);
        if (cartItemRepository.deleteByUserIdAndProductId(user.getId(), productId) > 0) {
            abandonedCartReminders.recordCartChange(user);
        }
    }

    @Transactional
    public void clearCart(Authentication auth) {
        User user = resolveUser(auth);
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
        String quotedCurrency
    ) {
        User user = resolveUser(auth);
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
                quotedTotalAmount, quotedCurrency)
        );
        cartItemRepository.deleteAllByUserId(user.getId());
        abandonedCartReminders.recordCartChange(user);
        return order;
    }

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