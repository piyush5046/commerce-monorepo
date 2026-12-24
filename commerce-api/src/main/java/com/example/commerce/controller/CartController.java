package com.example.commerce.controller;

import com.example.commerce.dto.CartItemRequestDTO;
import com.example.commerce.dto.CartCheckoutRequestDTO;
import com.example.commerce.dto.CartResponseDTO;
import com.example.commerce.dto.CheckoutQuoteDTO;
import com.example.commerce.dto.CouponCodeRequestDTO;
import com.example.commerce.dto.CouponQuoteDTO;
import com.example.commerce.dto.OrderResponseDTO;
import com.example.commerce.service.CartService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cart")
@CrossOrigin(origins = "http://localhost:4200")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartResponseDTO getCart(Authentication auth) {
        return cartService.getCart(auth);
    }

    @GetMapping("/buy-again/{orderId}")
    public CartService.BuyAgainPreview previewBuyAgain(@PathVariable Long orderId, Authentication auth) {
        return cartService.previewBuyAgain(auth, orderId);
    }

    @PostMapping("/buy-again/{orderId}")
    public CartResponseDTO buyAgain(@PathVariable Long orderId,
        @Valid @RequestBody CartService.BuyAgainRequest request, Authentication auth) {
        return cartService.buyAgain(auth, orderId, request);
    }

    @PostMapping("/items/{productId}")
    public CartResponseDTO addItem(
        @PathVariable Long productId,
        @Valid @RequestBody CartItemRequestDTO request,
        Authentication auth
    ) {
        return cartService.addItem(auth, productId, request);
    }

    @PutMapping("/items/{productId}")
    public CartResponseDTO updateItem(
        @PathVariable Long productId,
        @Valid @RequestBody CartItemRequestDTO request,
        Authentication auth
    ) {
        return cartService.updateItem(auth, productId, request);
    }

    @DeleteMapping("/items/{productId}")
    public ResponseEntity<Void> removeItem(@PathVariable Long productId, Authentication auth) {
        cartService.removeItem(auth, productId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> clearCart(Authentication auth) {
        cartService.clearCart(auth);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/coupon/preview")
    public CouponQuoteDTO previewCoupon(
        @Valid @RequestBody CouponCodeRequestDTO request,
        Authentication auth
    ) {
        return cartService.previewCoupon(auth, request);
    }

    @PostMapping("/checkout/quote")
    public CheckoutQuoteDTO quoteCheckout(
        @Valid @RequestBody CartCheckoutRequestDTO request,
        Authentication auth
    ) {
        return cartService.quoteCheckout(
            auth,
            request.shippingAddressId(),
            request.couponCode(),
            request.shippingOptionCode()
        );
    }

    @PostMapping("/checkout")
    public ResponseEntity<OrderResponseDTO> checkout(
        @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody CartCheckoutRequestDTO request,
        Authentication auth
    ) {
        OrderResponseDTO created = cartService.checkout(
            auth,
            idempotencyKey,
            request.shippingAddressId(),
            request.couponCode(),
            request.shippingOptionCode(),
            request.quotedTotalAmount(),
            request.quotedCurrency(),
            request.giftReservationTokens()
        );
        return ResponseEntity
            .created(URI.create("/api/orders/" + created.id()))
            .body(created);
    }
}