package com.example.commerce.controller;

import com.example.commerce.dto.StockAlertRequestDTO;
import com.example.commerce.dto.PriceDropAlertRequestDTO;
import com.example.commerce.dto.WishlistGiftQuantityRequestDTO;
import com.example.commerce.dto.WishlistGiftNoteRequestDTO;
import com.example.commerce.dto.WishlistGiftCategoryRequestDTO;
import com.example.commerce.dto.WishlistGiftRegistryEventRequestDTO;
import com.example.commerce.dto.WishlistEventReminderSettingsRequestDTO;
import com.example.commerce.dto.WishlistRegistryClosureRequestDTO;
import com.example.commerce.dto.WishlistItemResponseDTO;
import com.example.commerce.dto.WishlistPriorityRequestDTO;
import com.example.commerce.dto.WishlistShareStatusDTO;
import com.example.commerce.dto.WishlistShareTokenDTO;
import com.example.commerce.service.WishlistService;
import com.example.commerce.service.WishlistShareService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wishlist")
@CrossOrigin(origins = "http://localhost:4200")
public class WishlistController {

    private final WishlistService wishlistService;
    private final WishlistShareService shareService;

    public WishlistController(WishlistService wishlistService, WishlistShareService shareService) {
        this.wishlistService = wishlistService;
        this.shareService = shareService;
    }

    @GetMapping
    public List<WishlistItemResponseDTO> getWishlist(Authentication auth) {
        return wishlistService.getWishlist(auth);
    }

    @PostMapping("/{productId}")
    public WishlistItemResponseDTO addProduct(@PathVariable Long productId, Authentication auth) {
        return wishlistService.addProduct(auth, productId);
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> removeProduct(@PathVariable Long productId, Authentication auth) {
        wishlistService.removeProduct(auth, productId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{productId}/gift-reservation")
    public WishlistItemResponseDTO clearGiftReservation(
        @PathVariable Long productId,
        Authentication auth
    ) {
        return wishlistService.clearGiftReservation(auth, productId);
    }

    @DeleteMapping("/{productId}/purchased-elsewhere/{reportId}")
    public WishlistItemResponseDTO removePurchasedElsewhereReport(
        @PathVariable Long productId,
        @PathVariable Long reportId,
        Authentication auth
    ) {
        return wishlistService.removePurchasedElsewhereReport(auth, productId, reportId);
    }

    @PutMapping("/{productId}/gift-quantity")
    public WishlistItemResponseDTO setGiftQuantity(
        @PathVariable Long productId,
        @Valid @RequestBody WishlistGiftQuantityRequestDTO request,
        Authentication auth
    ) {
        return wishlistService.setGiftQuantity(auth, productId, request);
    }

    @PutMapping("/{productId}/priority")
    public WishlistItemResponseDTO setPriority(
        @PathVariable Long productId,
        @Valid @RequestBody WishlistPriorityRequestDTO request,
        Authentication auth
    ) {
        return wishlistService.setPriority(auth, productId, request);
    }

    @PutMapping("/{productId}/gift-note")
    public WishlistItemResponseDTO setGiftNote(
        @PathVariable Long productId,
        @Valid @RequestBody WishlistGiftNoteRequestDTO request,
        Authentication auth
    ) {
        return wishlistService.setGiftNote(auth, productId, request);
    }

    @PutMapping("/{productId}/gift-category")
    public WishlistItemResponseDTO setGiftCategory(
        @PathVariable Long productId,
        @Valid @RequestBody WishlistGiftCategoryRequestDTO request,
        Authentication auth
    ) {
        return wishlistService.setGiftCategory(auth, productId, request);
    }

    @PutMapping("/{productId}/stock-alert")
    public WishlistItemResponseDTO setStockAlert(
        @PathVariable Long productId,
        @Valid @RequestBody StockAlertRequestDTO request,
        Authentication auth
    ) {
        return wishlistService.setStockAlert(auth, productId, request);
    }

    @PutMapping("/{productId}/price-drop-alert")
    public WishlistItemResponseDTO setPriceDropAlert(
        @PathVariable Long productId,
        @Valid @RequestBody PriceDropAlertRequestDTO request,
        Authentication auth
    ) {
        return wishlistService.setPriceDropAlert(auth, productId, request);
    }

    @GetMapping("/share")
    public WishlistShareStatusDTO getShareStatus(Authentication auth) {
        return shareService.getShareStatus(auth);
    }

    @PutMapping("/share/event")
    public WishlistShareStatusDTO updateGiftRegistryEvent(
        @Valid @RequestBody WishlistGiftRegistryEventRequestDTO request,
        Authentication auth
    ) {
        return shareService.updateGiftRegistryEvent(auth, request);
    }

    @PutMapping("/share/reminder-settings")
    public WishlistShareStatusDTO updateGiftRegistryReminderSettings(
        @Valid @RequestBody WishlistEventReminderSettingsRequestDTO request,
        Authentication auth
    ) {
        return shareService.updateGiftRegistryReminderSettings(auth, request);
    }

    @PutMapping("/share/closed")
    public WishlistShareStatusDTO setRegistryClosed(
        @Valid @RequestBody WishlistRegistryClosureRequestDTO request,
        Authentication auth
    ) {
        return shareService.setRegistryClosed(auth, request);
    }

    @PostMapping("/share")
    public ResponseEntity<WishlistShareTokenDTO> createShareLink(Authentication auth) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(shareService.createShareLink(auth));
    }

    @DeleteMapping("/share")
    public ResponseEntity<Void> revokeShareLink(Authentication auth) {
        shareService.revokeShareLink(auth);
        return ResponseEntity.noContent().build();
    }
}
