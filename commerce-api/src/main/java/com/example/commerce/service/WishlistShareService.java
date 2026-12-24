package com.example.commerce.service;

import com.example.commerce.dto.SharedWishlistItemDTO;
import com.example.commerce.dto.SharedWishlistResponseDTO;
import com.example.commerce.dto.WishlistGiftPurchaseTokenDTO;
import com.example.commerce.dto.WishlistGiftReservationRequestDTO;
import com.example.commerce.dto.WishlistGiftReservationStatusDTO;
import com.example.commerce.dto.WishlistGiftReservationTokenDTO;
import com.example.commerce.dto.WishlistGiftRegistryEventRequestDTO;
import com.example.commerce.dto.WishlistEventReminderSettingsRequestDTO;
import com.example.commerce.dto.WishlistRegistryClosureRequestDTO;
import com.example.commerce.dto.WishlistShareStatusDTO;
import com.example.commerce.dto.WishlistShareTokenDTO;
import com.example.commerce.dto.WishlistRegistryDTO;
import com.example.commerce.dto.WishlistRegistryCreateRequestDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.User;
import com.example.commerce.entity.WishlistGiftReservation;
import com.example.commerce.entity.WishlistItem;
import com.example.commerce.entity.WishlistShareLink;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.repository.WishlistGiftReservationRepository;
import com.example.commerce.repository.WishlistItemRepository;
import com.example.commerce.repository.WishlistShareLinkRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class WishlistShareService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final WishlistShareLinkRepository shareRepository;
    private final WishlistItemRepository wishlistRepository;
    private final WishlistGiftReservationRepository giftReservationRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final GiftRegistrySettingsService giftRegistrySettings;
    private final WishlistRegistryAccessService registryAccess;
    private final WishlistRegistryActivityService registryActivity;

    public WishlistShareService(
        WishlistShareLinkRepository shareRepository,
        WishlistItemRepository wishlistRepository,
        WishlistGiftReservationRepository giftReservationRepository,
        ProductRepository productRepository,
        UserRepository userRepository,
        GiftRegistrySettingsService giftRegistrySettings,
        WishlistRegistryAccessService registryAccess,
        WishlistRegistryActivityService registryActivity
    ) {
        this.shareRepository = shareRepository;
        this.wishlistRepository = wishlistRepository;
        this.giftReservationRepository = giftReservationRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.giftRegistrySettings = giftRegistrySettings;
        this.registryAccess = registryAccess;
        this.registryActivity = registryActivity;
    }

    @Transactional
    public WishlistShareTokenDTO createShareLink(Authentication auth) {
        return createShareLink(auth, null);
    }

    @Transactional
    public WishlistShareTokenDTO createShareLink(Authentication auth, Long registryId) {
        User user = resolveUserForUpdate(auth);
        WishlistShareLink link = resolveRegistryForUpdate(user, registryId);
        if (wishlistRepository.findAllByRegistryIdOrderByCreatedAtDesc(link.getId()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add a product before sharing your wishlist.");
        }

        boolean wasActive = link.isActive();
        String token = newShareToken();
        link.setTokenHash(GuestOrderService.hash(token));
        link.setActive(true);
        shareRepository.save(link);
        registryActivity.record(
            link,
            user,
            "SHARE_LINK_CREATED",
            wasActive ? "Replaced the registry share link." : "Created a registry share link."
        );
        return new WishlistShareTokenDTO(token);
    }

    public WishlistShareStatusDTO getShareStatus(Authentication auth, Long registryId) {
        User user = resolveUser(auth);
        WishlistShareLink link = findRegistry(user.getId(), registryId);
        return link == null
            ? new WishlistShareStatusDTO(false, null, null, null, false)
            : toShareStatus(link);
    }

    public List<WishlistRegistryDTO> getRegistries(Authentication auth) {
        User user = resolveUser(auth);
        return registryAccess.visibleRegistryDTOs(user.getId());
    }

    @Transactional
    public WishlistRegistryDTO createRegistry(
        Authentication auth,
        WishlistRegistryCreateRequestDTO request
    ) {
        User user = resolveUserForUpdate(auth);
        List<WishlistShareLink> existing = shareRepository.findAllByUserIdOrderByCreatedAtAsc(user.getId());
        WishlistShareLink link = new WishlistShareLink();
        link.setUser(user);
        link.setRegistryName(request.name().strip());
        link.setDefaultRegistry(existing.isEmpty());
        link.setActive(false);
        link.setTokenHash(GuestOrderService.hash(newShareToken()));
        return registryAccess.toDTO(shareRepository.save(link), true);
    }

    @Transactional
    public WishlistShareStatusDTO updateGiftRegistryEvent(
        Authentication auth,
        WishlistGiftRegistryEventRequestDTO request,
        Long registryId
    ) {
        User user = resolveUserForUpdate(auth);
        WishlistShareLink link = resolveRegistryForUpdate(user, registryId);
        String eventName = normalizeOptionalText(request.eventName());
        String eventNote = normalizeOptionalText(request.eventNote());
        boolean changed = !Objects.equals(link.getEventName(), eventName)
            || !Objects.equals(link.getEventDate(), request.eventDate())
            || !Objects.equals(link.getEventNote(), eventNote);
        if (!Objects.equals(link.getEventDate(), request.eventDate())) {
            link.invalidateEventReminder();
        }
        link.setEventName(eventName);
        link.setEventDate(request.eventDate());
        link.setEventNote(eventNote);
        if (changed) {
            registryActivity.record(link, user, "EVENT_DETAILS_UPDATED", "Updated registry event details.");
        }
        return toShareStatus(shareRepository.save(link));
    }

    @Transactional
    public WishlistShareStatusDTO updateGiftRegistryReminderSettings(
        Authentication auth,
        WishlistEventReminderSettingsRequestDTO request,
        Long registryId
    ) {
        if (!List.of(1, 7, 14).contains(request.daysBefore())) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Reminder timing must be 1, 7, or 14 days before the event."
            );
        }
        User user = resolveUserForUpdate(auth);
        WishlistShareLink link = resolveRegistryForUpdate(user, registryId);
        boolean changed = link.isEventReminderEnabled() != request.enabled()
            || link.getEventReminderDaysBefore() != request.daysBefore();
        if (changed) {
            link.invalidateEventReminder();
        }
        link.setEventReminderEnabled(request.enabled());
        link.setEventReminderDaysBefore(request.daysBefore());
        if (changed) {
            registryActivity.record(
                link,
                user,
                "REMINDER_SETTINGS_UPDATED",
                "Updated registry reminder settings."
            );
        }
        return toShareStatus(shareRepository.save(link));
    }

    @Transactional
    public WishlistShareStatusDTO setRegistryClosed(
        Authentication auth,
        WishlistRegistryClosureRequestDTO request,
        Long registryId
    ) {
        User user = resolveUserForUpdate(auth);
        WishlistShareLink link = resolveRegistryForUpdate(user, registryId);
        boolean changed = link.isClosed() != request.closed();
        link.setClosed(request.closed());
        if (changed) {
            registryActivity.record(
                link,
                user,
                request.closed() ? "REGISTRY_CLOSED" : "REGISTRY_REOPENED",
                request.closed() ? "Closed the registry to new reservations." : "Reopened the registry."
            );
        }
        return toShareStatus(shareRepository.save(link));
    }

    @Transactional
    public void revokeShareLink(Authentication auth, Long registryId) {
        User user = resolveUserForUpdate(auth);
        WishlistShareLink link = resolveRegistryForUpdate(user, registryId);
        boolean wasActive = link.isActive();
        link.setActive(false);
        if (wasActive) {
            registryActivity.record(link, user, "SHARE_LINK_REVOKED", "Revoked the registry share link.");
        }
        shareRepository.save(link);
    }

    public WishlistShareStatusDTO getShareStatus(Authentication auth) {
        return getShareStatus(auth, null);
    }

    @Transactional
    public WishlistShareStatusDTO updateGiftRegistryEvent(
        Authentication auth,
        WishlistGiftRegistryEventRequestDTO request
    ) {
        return updateGiftRegistryEvent(auth, request, null);
    }

    @Transactional
    public WishlistShareStatusDTO updateGiftRegistryReminderSettings(
        Authentication auth,
        WishlistEventReminderSettingsRequestDTO request
    ) {
        return updateGiftRegistryReminderSettings(auth, request, null);
    }

    @Transactional
    public WishlistShareStatusDTO setRegistryClosed(
        Authentication auth,
        WishlistRegistryClosureRequestDTO request
    ) {
        return setRegistryClosed(auth, request, null);
    }

    @Transactional
    public void revokeShareLink(Authentication auth) {
        revokeShareLink(auth, null);
    }

    public SharedWishlistResponseDTO getSharedWishlist(String token) {
        WishlistShareLink link = shareRepository.findByTokenHashAndActiveTrue(GuestOrderService.hash(token))
            .orElseThrow(() -> new ResourceNotFoundException("Shared wishlist not found."));
        List<WishlistItem> items = wishlistRepository.findAllByRegistryIdOrderByCreatedAtDesc(link.getId());
        if (items.isEmpty()) {
            return new SharedWishlistResponseDTO(
                List.of(),
                link.getEventName(),
                link.getEventDate(),
                link.getEventNote(),
                link.isClosed()
            );
        }
        Map<Long, int[]> giftQuantities = giftReservationRepository
            .findActiveQuantitiesByShareLinkId(link.getId()).stream()
            .collect(Collectors.toMap(
                row -> (Long) row[0],
                row -> new int[] {
                    Math.toIntExact(((Number) row[1]).longValue()),
                    Math.toIntExact(((Number) row[2]).longValue())
                }
            ));

        Map<Long, long[]> variantStats = productRepository.summarizeVariants(
            items.stream().map(item -> item.getProduct().getId()).toList()
        ).stream().collect(Collectors.toMap(
            row -> (Long) row[0],
            row -> new long[] {((Number) row[1]).longValue(), ((Number) row[2]).longValue()}
        ));

        return new SharedWishlistResponseDTO(items.stream().map(item -> {
            Product product = item.getProduct();
            long[] stats = variantStats.getOrDefault(product.getId(), new long[] {0, 0});
            int totalStock = (int) Math.min(Integer.MAX_VALUE, product.getStockQuantity() + stats[1]);
            int[] giftCounts = giftQuantities.getOrDefault(item.getId(), new int[] {0, 0});
            int reservedQuantity = giftCounts[0];
            int purchasedQuantity = giftCounts[1];
            int desiredQuantity = item.getDesiredGiftQuantity();
            return new SharedWishlistItemDTO(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getPrice(),
                product.getStockQuantity(),
                totalStock,
                stats[0] > 0,
                product.getImageUrl(),
                reservedQuantity + purchasedQuantity > 0,
                desiredQuantity,
                reservedQuantity,
                purchasedQuantity,
                Math.max(0, desiredQuantity - reservedQuantity - purchasedQuantity),
                item.getPriority(),
                item.getGiftNote(),
                item.getGiftCategory()
            );
        }).toList(), link.getEventName(), link.getEventDate(), link.getEventNote(), link.isClosed());
    }

    @Transactional
    public WishlistGiftReservationTokenDTO reserveGift(
        String token,
        Long productId,
        WishlistGiftReservationRequestDTO request
    ) {
        WishlistShareLink link = shareRepository
            .findActiveByTokenHashForUpdate(GuestOrderService.hash(token))
            .orElseThrow(() -> new ResourceNotFoundException("Shared wishlist not found."));
        if (link.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This gift registry is closed.");
        }
        WishlistItem item = wishlistRepository
            .findByRegistryIdAndProductIdForUpdate(link.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException("Wishlist item not found."));
        int requestedQuantity = request == null || request.quantity() == null ? 1 : request.quantity();
        if (requestedQuantity < 1) {
            throw new IllegalArgumentException("Gift reservation quantity must be at least one.");
        }
        Instant now = Instant.now();
        int remainingQuantity = remainingGiftQuantity(link, productId, item, now);
        if (requestedQuantity > remainingQuantity) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "The requested quantity exceeds the remaining gift quantity."
            );
        }

        WishlistGiftReservation reservation = new WishlistGiftReservation();
        reservation.setShareLink(link);
        reservation.setWishlistItem(item);
        String reservationToken = newGiftClaimToken();
        reservation.setTokenHash(GuestOrderService.hash(reservationToken));
        reservation.setQuantity(requestedQuantity);
        reservation.setExpiresAt(now.plus(giftRegistrySettings.reservationHoldDuration()));
        reservation.setActive(true);
        giftReservationRepository.save(reservation);
        return new WishlistGiftReservationTokenDTO(
            reservationToken,
            requestedQuantity,
            reservation.getExpiresAt()
        );
    }

    @Transactional
    public WishlistGiftPurchaseTokenDTO markGiftPurchasedElsewhere(
        String token,
        Long productId,
        WishlistGiftReservationRequestDTO request
    ) {
        WishlistShareLink link = shareRepository
            .findActiveByTokenHashForUpdate(GuestOrderService.hash(token))
            .orElseThrow(() -> new ResourceNotFoundException("Shared wishlist not found."));
        if (link.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This gift registry is closed.");
        }
        WishlistItem item = wishlistRepository
            .findByRegistryIdAndProductIdForUpdate(link.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException("Wishlist item not found."));
        int requestedQuantity = request == null || request.quantity() == null ? 1 : request.quantity();
        if (requestedQuantity < 1) {
            throw new IllegalArgumentException("Gift purchase quantity must be at least one.");
        }
        Instant now = Instant.now();
        int remainingQuantity = remainingGiftQuantity(link, productId, item, now);
        if (requestedQuantity > remainingQuantity) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "The requested quantity exceeds the remaining gift quantity."
            );
        }

        String purchaseToken = newGiftClaimToken();
        WishlistGiftReservation purchase = new WishlistGiftReservation();
        purchase.setShareLink(link);
        purchase.setWishlistItem(item);
        purchase.setTokenHash(GuestOrderService.hash(purchaseToken));
        purchase.setQuantity(requestedQuantity);
        purchase.setExpiresAt(now);
        purchase.setPurchased(true);
        giftReservationRepository.save(purchase);
        return new WishlistGiftPurchaseTokenDTO(purchaseToken, requestedQuantity);
    }

    @Transactional
    public WishlistGiftReservationStatusDTO getGiftReservationStatus(String reservationToken) {
        WishlistGiftReservation reservation = giftReservationRepository
            .findByTokenHashForUpdate(GuestOrderService.hash(reservationToken))
            .orElseThrow(() -> new ResourceNotFoundException("Gift reservation not found."));
        boolean expired = reservation.isExpiredUnorderedAt(Instant.now());
        if (expired) {
            reservation.setActive(false);
            giftReservationRepository.save(reservation);
        }
        return new WishlistGiftReservationStatusDTO(
            reservation.getExpiresAt(),
            reservation.isActive() && reservation.getOrderId() == null && !reservation.isPurchased(),
            expired
        );
    }

    @Transactional
    public void cancelGiftReservation(String reservationToken) {
        WishlistGiftReservation reservation = giftReservationRepository
            .findActiveByTokenHashForUpdate(GuestOrderService.hash(reservationToken))
            .orElseThrow(() -> new ResourceNotFoundException("Gift reservation not found."));
        if (reservation.getOrderId() != null || reservation.isPurchased()) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "A gift reservation in checkout or already purchased cannot be canceled."
            );
        }
        if (reservation.isExpiredUnorderedAt(Instant.now())) {
            reservation.setActive(false);
            giftReservationRepository.save(reservation);
            return;
        }
        reservation.setActive(false);
        giftReservationRepository.save(reservation);
    }

    @Transactional
    public void cancelGiftPurchasedElsewhere(String purchaseToken) {
        WishlistGiftReservation purchase = giftReservationRepository
            .findByTokenHashForUpdate(GuestOrderService.hash(purchaseToken))
            .orElseThrow(() -> new ResourceNotFoundException("Gift purchase report not found."));
        if (purchase.getOrderId() != null || !purchase.isPurchased()) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Only a purchase reported outside the app can be canceled."
            );
        }
        purchase.setActive(false);
        giftReservationRepository.save(purchase);
    }

    private int remainingGiftQuantity(
        WishlistShareLink link,
        Long productId,
        WishlistItem item,
        Instant now
    ) {
        giftReservationRepository.expireUnorderedReservationsForRegistryProduct(
            link.getId(),
            productId,
            now
        );
        int reservedQuantity = Math.toIntExact(
            giftReservationRepository.sumActiveQuantityByRegistryIdAndProductId(
                link.getId(),
                productId
            )
        );
        int purchasedQuantity = Math.toIntExact(
            giftReservationRepository.sumPurchasedQuantityByRegistryIdAndProductId(
                link.getId(),
                productId
            )
        );
        return item.getDesiredGiftQuantity() - reservedQuantity - purchasedQuantity;
    }

    private String newGiftClaimToken() {
        byte[] random = new byte[32];
        SECURE_RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private String newShareToken() {
        byte[] random = new byte[32];
        SECURE_RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private WishlistShareStatusDTO toShareStatus(WishlistShareLink link) {
        return new WishlistShareStatusDTO(
            link.isActive(),
            link.getEventName(),
            link.getEventDate(),
            link.getEventNote(),
            link.isClosed(),
            link.isEventReminderEnabled(),
            link.getEventReminderDaysBefore()
        );
    }

    private WishlistShareLink findRegistry(Long userId, Long registryId) {
        if (registryId == null) {
            return shareRepository.findByUserIdAndDefaultRegistryTrue(userId).orElse(null);
        }
        return registryAccess.findVisibleRegistry(userId, registryId)
            .orElseThrow(() -> new ResourceNotFoundException("Gift registry not found."));
    }

    private WishlistShareLink resolveRegistryForUpdate(User user, Long registryId) {
        if (registryId != null) {
            return registryAccess.requireVisibleRegistryForUpdate(user.getId(), registryId);
        }
        return shareRepository.findDefaultByUserIdForUpdate(user.getId())
            .orElseGet(() -> createDefaultRegistry(user));
    }

    private WishlistShareLink createDefaultRegistry(User user) {
        WishlistShareLink registry = new WishlistShareLink();
        registry.setUser(user);
        registry.setRegistryName("My Registry");
        registry.setDefaultRegistry(true);
        registry.setActive(false);
        registry.setTokenHash(GuestOrderService.hash(newShareToken()));
        return shareRepository.save(registry);
    }

    private String normalizeOptionalText(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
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
        return userRepository.findByEmailForUpdate(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }
}
