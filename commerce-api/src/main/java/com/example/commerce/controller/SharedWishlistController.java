package com.example.commerce.controller;

import com.example.commerce.dto.SharedWishlistResponseDTO;
import com.example.commerce.dto.WishlistGiftPurchaseTokenDTO;
import com.example.commerce.dto.WishlistGiftReservationRequestDTO;
import com.example.commerce.dto.WishlistGiftReservationStatusDTO;
import com.example.commerce.dto.WishlistGiftReservationTokenDTO;
import com.example.commerce.service.WishlistShareService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shared-wishlists")
@CrossOrigin(origins = "http://localhost:4200")
public class SharedWishlistController {

    private final WishlistShareService shareService;

    public SharedWishlistController(WishlistShareService shareService) {
        this.shareService = shareService;
    }

    @GetMapping("/{token}")
    public ResponseEntity<SharedWishlistResponseDTO> getSharedWishlist(@PathVariable String token) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(shareService.getSharedWishlist(token));
    }

    @PostMapping("/{token}/products/{productId}/reservation")
    public ResponseEntity<WishlistGiftReservationTokenDTO> reserveGift(
        @PathVariable String token,
        @PathVariable Long productId,
        @Valid @RequestBody(required = false) WishlistGiftReservationRequestDTO request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(shareService.reserveGift(token, productId, request));
    }

    @PostMapping("/{token}/products/{productId}/purchased-elsewhere")
    public ResponseEntity<WishlistGiftPurchaseTokenDTO> markGiftPurchasedElsewhere(
        @PathVariable String token,
        @PathVariable Long productId,
        @Valid @RequestBody(required = false) WishlistGiftReservationRequestDTO request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(shareService.markGiftPurchasedElsewhere(token, productId, request));
    }

    @DeleteMapping("/purchased-elsewhere/{purchaseToken}")
    public ResponseEntity<Void> cancelGiftPurchasedElsewhere(@PathVariable String purchaseToken) {
        shareService.cancelGiftPurchasedElsewhere(purchaseToken);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/reservations/{reservationToken}")
    public ResponseEntity<WishlistGiftReservationStatusDTO> getReservationStatus(
        @PathVariable String reservationToken
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(shareService.getGiftReservationStatus(reservationToken));
    }

    @DeleteMapping("/reservations/{reservationToken}")
    public ResponseEntity<Void> cancelGiftReservation(@PathVariable String reservationToken) {
        shareService.cancelGiftReservation(reservationToken);
        return ResponseEntity.noContent().build();
    }
}
