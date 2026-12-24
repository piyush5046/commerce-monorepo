package com.example.commerce.service;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.User;
import com.example.commerce.entity.WishlistGiftReservation;
import com.example.commerce.entity.WishlistShareLink;
import com.example.commerce.repository.WishlistGiftReservationRepository;
import com.example.commerce.repository.WishlistItemRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GiftRegistryPurchaseService {

    private final WishlistGiftReservationRepository reservationRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final NotificationOutboxService notificationOutboxService;

    public GiftRegistryPurchaseService(
        WishlistGiftReservationRepository reservationRepository,
        WishlistItemRepository wishlistItemRepository,
        NotificationOutboxService notificationOutboxService
    ) {
        this.reservationRepository = reservationRepository;
        this.wishlistItemRepository = wishlistItemRepository;
        this.notificationOutboxService = notificationOutboxService;
    }

    @Transactional
    public List<WishlistGiftReservation> validateClaims(
        List<String> tokens,
        Map<Long, Integer> requestedQuantityByProduct,
        Map<Long, Product> productsById
    ) {
        if (tokens == null || tokens.isEmpty()) return List.of();

        Map<Long, Long> purchasedQuantityByFamily = new HashMap<>();
        for (Map.Entry<Long, Integer> entry : requestedQuantityByProduct.entrySet()) {
            Product product = productsById.get(entry.getKey());
            Long familyId = product.getParentProduct() == null
                ? product.getId()
                : product.getParentProduct().getId();
            purchasedQuantityByFamily.merge(familyId, (long) entry.getValue(), Long::sum);
        }

        Set<String> seenTokenHashes = new HashSet<>();
        Map<Long, Long> claimedQuantityByFamily = new HashMap<>();
        List<WishlistGiftReservation> claims = new ArrayList<>();
        for (String token : tokens) {
            String tokenHash = GuestOrderService.hash(token);
            if (!seenTokenHashes.add(tokenHash)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate gift reservation token.");
            }
            WishlistGiftReservation claim = reservationRepository.findActiveByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A gift reservation is no longer available for checkout."
                ));
            if (claim.getOrderId() != null || claim.isPurchased()) {
                throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A gift reservation is already attached to an order."
                );
            }
            if (claim.isExpiredUnorderedAt(Instant.now())) {
                throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A gift reservation has expired."
                );
            }
            Long familyId = claim.getWishlistItem().getProduct().getId();
            claimedQuantityByFamily.merge(familyId, (long) claim.getQuantity(), Long::sum);
            claims.add(claim);
        }

        for (Map.Entry<Long, Long> entry : claimedQuantityByFamily.entrySet()) {
            if (entry.getValue() > purchasedQuantityByFamily.getOrDefault(entry.getKey(), 0L)) {
                throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Add the reserved gift quantity to your cart before checking out."
                );
            }
        }
        return claims;
    }

    @Transactional
    public void attachClaimsToOrder(List<WishlistGiftReservation> claims, Order order) {
        for (WishlistGiftReservation claim : claims) {
            claim.setOrderId(order.getId());
        }
        reservationRepository.saveAll(claims);
    }

    @Transactional
    public void markClaimsPurchased(Long orderId) {
        List<WishlistGiftReservation> claims = reservationRepository.findActiveByOrderIdForUpdate(orderId);
        Map<Long, WishlistShareLink> registriesById = new LinkedHashMap<>();
        Map<Long, Map<Long, GiftPurchaseSummary>> purchasesByRegistry = new LinkedHashMap<>();
        for (WishlistGiftReservation claim : claims) {
            if (claim.isPurchased()) continue;
            claim.setPurchased(true);
            WishlistShareLink registry = claim.getShareLink();
            registriesById.put(registry.getId(), registry);
            Map<Long, GiftPurchaseSummary> registryPurchases = purchasesByRegistry.computeIfAbsent(
                registry.getId(),
                ignored -> new LinkedHashMap<>()
            );
            Long wishlistItemId = claim.getWishlistItem().getId();
            GiftPurchaseSummary previous = registryPurchases.get(wishlistItemId);
            registryPurchases.put(
                wishlistItemId,
                new GiftPurchaseSummary(
                    claim.getQuantity() + (previous == null ? 0 : previous.purchasedQuantity())
                )
            );
        }
        reservationRepository.saveAll(claims);
        reservationRepository.flush();
        for (Map.Entry<Long, Map<Long, GiftPurchaseSummary>> entry : purchasesByRegistry.entrySet()) {
            WishlistShareLink registry = registriesById.get(entry.getKey());
            User owner = registry.getUser();
            notificationOutboxService.enqueueAccountMessage(
                "gift-registry-purchase:" + orderId + ":" + registry.getId(),
                owner.getEmail(),
                "Your gift registry was updated",
                purchaseProgress(registry, entry.getValue())
            );
        }
    }

    @Transactional
    public void releaseClaimsForOrder(Long orderId) {
        List<WishlistGiftReservation> claims = reservationRepository.findActiveByOrderIdForUpdate(orderId);
        for (WishlistGiftReservation claim : claims) {
            if (!claim.isPurchased()) {
                claim.setActive(false);
                claim.setOrderId(null);
            }
        }
        reservationRepository.saveAll(claims);
    }

    private String purchaseProgress(
        WishlistShareLink registry,
        Map<Long, GiftPurchaseSummary> purchases
    ) {
        long purchasedInOrder = purchases.values().stream()
            .mapToLong(GiftPurchaseSummary::purchasedQuantity)
            .sum();
        long desired = wishlistItemRepository.sumDesiredGiftQuantityByRegistryId(registry.getId());
        long reserved = reservationRepository.sumReservedQuantityByRegistryId(registry.getId());
        long purchased = reservationRepository.sumPurchasedQuantityByRegistryId(registry.getId());
        long remaining = Math.max(0, desired - reserved - purchased);
        return "Someone purchased " + purchasedInOrder + " gift(s) from your registry.\n"
            + "Registry progress: " + purchased + " of " + desired + " desired gifts purchased; "
            + reserved + " reserved; " + remaining + " remaining.\n\n"
            + "The buyer's identity remains private.";
    }

    private record GiftPurchaseSummary(int purchasedQuantity) {}
}
