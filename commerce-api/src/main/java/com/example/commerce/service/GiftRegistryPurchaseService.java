package com.example.commerce.service;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.WishlistGiftReservation;
import com.example.commerce.repository.WishlistGiftReservationRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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

    public GiftRegistryPurchaseService(WishlistGiftReservationRepository reservationRepository) {
        this.reservationRepository = reservationRepository;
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
        for (WishlistGiftReservation claim : claims) {
            claim.setPurchased(true);
        }
        reservationRepository.saveAll(claims);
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
}
