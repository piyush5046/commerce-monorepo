package com.example.commerce.controller;

import com.example.commerce.dto.PriceDropAlertRequestDTO;
import com.example.commerce.dto.StockAlertRequestDTO;
import com.example.commerce.dto.VariantPriceDropAlertStatusDTO;
import com.example.commerce.dto.VariantStockAlertStatusDTO;
import com.example.commerce.dto.WishlistGiftQuantityRequestDTO;
import com.example.commerce.dto.WishlistGiftNoteRequestDTO;
import com.example.commerce.dto.WishlistGiftCategoryRequestDTO;
import com.example.commerce.dto.WishlistGiftThankYouRequestDTO;
import com.example.commerce.dto.WishlistGiftRegistryEventRequestDTO;
import com.example.commerce.dto.WishlistEventReminderSettingsRequestDTO;
import com.example.commerce.dto.WishlistRegistryClosureRequestDTO;
import com.example.commerce.dto.WishlistItemResponseDTO;
import com.example.commerce.dto.WishlistPriorityRequestDTO;
import com.example.commerce.dto.WishlistShareStatusDTO;
import com.example.commerce.dto.WishlistShareTokenDTO;
import com.example.commerce.dto.WishlistRegistryDTO;
import com.example.commerce.dto.WishlistRegistryCreateRequestDTO;
import com.example.commerce.dto.WishlistRegistryCollaboratorDTO;
import com.example.commerce.dto.WishlistRegistryInvitationDTO;
import com.example.commerce.dto.WishlistRegistryInviteRequestDTO;
import com.example.commerce.dto.WishlistRegistryActivityDTO;
import com.example.commerce.service.WishlistService;
import com.example.commerce.service.WishlistRegistryActivityService;
import com.example.commerce.service.WishlistRegistryCollaboratorService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wishlist")
@CrossOrigin(origins = "http://localhost:4200")
public class WishlistController {

    private final WishlistService wishlistService;
    private final WishlistShareService shareService;
    private final WishlistRegistryCollaboratorService collaboratorService;
    private final WishlistRegistryActivityService activityService;

    public WishlistController(
        WishlistService wishlistService,
        WishlistShareService shareService,
        WishlistRegistryCollaboratorService collaboratorService,
        WishlistRegistryActivityService activityService
    ) {
        this.wishlistService = wishlistService;
        this.shareService = shareService;
        this.collaboratorService = collaboratorService;
        this.activityService = activityService;
    }

    @GetMapping("/registries")
    public List<WishlistRegistryDTO> getRegistries(Authentication auth) {
        return shareService.getRegistries(auth);
    }

    @PostMapping("/registries")
    public WishlistRegistryDTO createRegistry(
        @Valid @RequestBody WishlistRegistryCreateRequestDTO request,
        Authentication auth
    ) {
        return shareService.createRegistry(auth, request);
    }

    @GetMapping("/registries/{registryId}/activity")
    public ResponseEntity<List<WishlistRegistryActivityDTO>> getRegistryActivity(
        @PathVariable Long registryId,
        Authentication auth
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(activityService.getActivity(auth, registryId));
    }

    @PostMapping("/registries/{registryId}/collaborators")
    public WishlistRegistryCollaboratorDTO inviteCollaborator(
        @PathVariable Long registryId,
        @Valid @RequestBody WishlistRegistryInviteRequestDTO request,
        Authentication auth
    ) {
        return collaboratorService.invite(auth, registryId, request);
    }

    @GetMapping("/registries/{registryId}/collaborators")
    public List<WishlistRegistryCollaboratorDTO> getCollaborators(
        @PathVariable Long registryId,
        Authentication auth
    ) {
        return collaboratorService.getCollaborators(auth, registryId);
    }

    @DeleteMapping("/registries/{registryId}/collaborators/{userId}")
    public ResponseEntity<Void> revokeCollaborator(
        @PathVariable Long registryId,
        @PathVariable Long userId,
        Authentication auth
    ) {
        collaboratorService.revoke(auth, registryId, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/collaborator-invitations")
    public List<WishlistRegistryInvitationDTO> getCollaboratorInvitations(Authentication auth) {
        return collaboratorService.getPendingInvitations(auth);
    }

    @PostMapping("/collaborator-invitations/{invitationId}/accept")
    public WishlistRegistryDTO acceptCollaboratorInvitation(
        @PathVariable Long invitationId,
        Authentication auth
    ) {
        return collaboratorService.acceptInvitation(auth, invitationId);
    }

    @PostMapping("/collaborator-invitations/{invitationId}/decline")
    public ResponseEntity<Void> declineCollaboratorInvitation(
        @PathVariable Long invitationId,
        Authentication auth
    ) {
        collaboratorService.declineInvitation(auth, invitationId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    public List<WishlistItemResponseDTO> getWishlist(
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.getWishlist(auth, registryId);
    }

    @PostMapping("/{productId}")
    public WishlistItemResponseDTO addProduct(
        @PathVariable Long productId,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.addProduct(auth, productId, registryId);
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> removeProduct(
        @PathVariable Long productId,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        wishlistService.removeProduct(auth, productId, registryId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{productId}/gift-reservation")
    public WishlistItemResponseDTO clearGiftReservation(
        @PathVariable Long productId,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.clearGiftReservation(auth, productId, registryId);
    }

    @DeleteMapping("/{productId}/purchased-elsewhere/{reportId}")
    public WishlistItemResponseDTO removePurchasedElsewhereReport(
        @PathVariable Long productId,
        @PathVariable Long reportId,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.removePurchasedElsewhereReport(auth, productId, reportId, registryId);
    }

    @PutMapping("/{productId}/gift-thank-you/{purchaseId}")
    public WishlistItemResponseDTO updateGiftThankYou(
        @PathVariable Long productId,
        @PathVariable Long purchaseId,
        @Valid @RequestBody WishlistGiftThankYouRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.updateGiftThankYou(auth, productId, purchaseId, request, registryId);
    }

    @PutMapping("/{productId}/gift-quantity")
    public WishlistItemResponseDTO setGiftQuantity(
        @PathVariable Long productId,
        @Valid @RequestBody WishlistGiftQuantityRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.setGiftQuantity(auth, productId, request, registryId);
    }

    @PutMapping("/{productId}/priority")
    public WishlistItemResponseDTO setPriority(
        @PathVariable Long productId,
        @Valid @RequestBody WishlistPriorityRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.setPriority(auth, productId, request, registryId);
    }

    @PutMapping("/{productId}/gift-note")
    public WishlistItemResponseDTO setGiftNote(
        @PathVariable Long productId,
        @Valid @RequestBody WishlistGiftNoteRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.setGiftNote(auth, productId, request, registryId);
    }

    @PutMapping("/{productId}/gift-category")
    public WishlistItemResponseDTO setGiftCategory(
        @PathVariable Long productId,
        @Valid @RequestBody WishlistGiftCategoryRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.setGiftCategory(auth, productId, request, registryId);
    }

    @PutMapping("/{productId}/stock-alert")
    public WishlistItemResponseDTO setStockAlert(
        @PathVariable Long productId,
        @Valid @RequestBody StockAlertRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.setStockAlert(auth, productId, request, registryId);
    }

    @GetMapping("/{productId}/variants/{variantId}/stock-alert")
    public ResponseEntity<VariantStockAlertStatusDTO> getVariantStockAlert(
        @PathVariable Long productId,
        @PathVariable Long variantId,
        Authentication auth
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(wishlistService.getVariantStockAlert(auth, productId, variantId));
    }

    @PutMapping("/{productId}/variants/{variantId}/stock-alert")
    public VariantStockAlertStatusDTO setVariantStockAlert(
        @PathVariable Long productId,
        @PathVariable Long variantId,
        @Valid @RequestBody StockAlertRequestDTO request,
        Authentication auth
    ) {
        return wishlistService.setVariantStockAlert(auth, productId, variantId, request);
    }

    @GetMapping("/{productId}/variants/{variantId}/price-drop-alert")
    public ResponseEntity<VariantPriceDropAlertStatusDTO> getVariantPriceDropAlert(
        @PathVariable Long productId,
        @PathVariable Long variantId,
        Authentication auth
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(wishlistService.getVariantPriceDropAlert(auth, productId, variantId));
    }

    @PutMapping("/{productId}/variants/{variantId}/price-drop-alert")
    public VariantPriceDropAlertStatusDTO setVariantPriceDropAlert(
        @PathVariable Long productId,
        @PathVariable Long variantId,
        @Valid @RequestBody PriceDropAlertRequestDTO request,
        Authentication auth
    ) {
        return wishlistService.setVariantPriceDropAlert(auth, productId, variantId, request);
    }

    @PutMapping("/{productId}/price-drop-alert")
    public WishlistItemResponseDTO setPriceDropAlert(
        @PathVariable Long productId,
        @Valid @RequestBody PriceDropAlertRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return wishlistService.setPriceDropAlert(auth, productId, request, registryId);
    }

    @GetMapping("/share")
    public WishlistShareStatusDTO getShareStatus(
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return shareService.getShareStatus(auth, registryId);
    }

    @PutMapping("/share/event")
    public WishlistShareStatusDTO updateGiftRegistryEvent(
        @Valid @RequestBody WishlistGiftRegistryEventRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return shareService.updateGiftRegistryEvent(auth, request, registryId);
    }

    @PutMapping("/share/reminder-settings")
    public WishlistShareStatusDTO updateGiftRegistryReminderSettings(
        @Valid @RequestBody WishlistEventReminderSettingsRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return shareService.updateGiftRegistryReminderSettings(auth, request, registryId);
    }

    @PutMapping("/share/closed")
    public WishlistShareStatusDTO setRegistryClosed(
        @Valid @RequestBody WishlistRegistryClosureRequestDTO request,
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return shareService.setRegistryClosed(auth, request, registryId);
    }

    @PostMapping("/share")
    public ResponseEntity<WishlistShareTokenDTO> createShareLink(
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(shareService.createShareLink(auth, registryId));
    }

    @DeleteMapping("/share")
    public ResponseEntity<Void> revokeShareLink(
        @RequestParam(required = false) Long registryId,
        Authentication auth
    ) {
        shareService.revokeShareLink(auth, registryId);
        return ResponseEntity.noContent().build();
    }
}
