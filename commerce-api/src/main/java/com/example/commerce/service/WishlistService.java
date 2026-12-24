package com.example.commerce.service;

import com.example.commerce.dto.PriceDropAlertRequestDTO;
import com.example.commerce.dto.StockAlertRequestDTO;
import com.example.commerce.dto.VariantPriceDropAlertStatusDTO;
import com.example.commerce.dto.VariantStockAlertStatusDTO;
import com.example.commerce.dto.WishlistGiftQuantityRequestDTO;
import com.example.commerce.dto.WishlistGiftNoteRequestDTO;
import com.example.commerce.dto.WishlistGiftCategoryRequestDTO;
import com.example.commerce.dto.WishlistItemResponseDTO;
import com.example.commerce.dto.WishlistGiftPurchaseReportDTO;
import com.example.commerce.dto.WishlistGiftThankYouDTO;
import com.example.commerce.dto.WishlistGiftThankYouRequestDTO;
import com.example.commerce.dto.WishlistPriorityRequestDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.StockAlertSubscription;
import com.example.commerce.entity.User;
import com.example.commerce.entity.WishlistGiftReservation;
import com.example.commerce.entity.WishlistItem;
import com.example.commerce.entity.WishlistShareLink;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.WishlistGiftReservationRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.repository.WishlistItemRepository;
import com.example.commerce.repository.WishlistShareLinkRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class WishlistService {

    private final WishlistItemRepository wishlistRepository;
    private final StockAlertSubscriptionRepository alertRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final PriceDropAlertService priceDropAlertService;
    private final WishlistGiftReservationRepository giftReservationRepository;
    private final WishlistShareLinkRepository shareRepository;
    private final WishlistRegistryAccessService registryAccess;
    private final WishlistRegistryActivityService registryActivity;

    public WishlistService(
        WishlistItemRepository wishlistRepository,
        StockAlertSubscriptionRepository alertRepository,
        ProductRepository productRepository,
        UserRepository userRepository,
        PriceDropAlertService priceDropAlertService,
        WishlistGiftReservationRepository giftReservationRepository,
        WishlistShareLinkRepository shareRepository,
        WishlistRegistryAccessService registryAccess,
        WishlistRegistryActivityService registryActivity
    ) {
        this.wishlistRepository = wishlistRepository;
        this.alertRepository = alertRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.priceDropAlertService = priceDropAlertService;
        this.giftReservationRepository = giftReservationRepository;
        this.shareRepository = shareRepository;
        this.registryAccess = registryAccess;
        this.registryActivity = registryActivity;
    }

    public List<WishlistItemResponseDTO> getWishlist(Authentication auth, Long registryId) {
        User user = resolveUser(auth);
        WishlistShareLink registry = findRegistry(user.getId(), registryId);
        if (registry == null) return List.of();
        Long ownerId = registry.getUser().getId();
        List<WishlistItem> items = wishlistRepository.findAllByRegistryIdOrderByCreatedAtDesc(registry.getId());
        Set<Long> activeAlerts = Set.copyOf(alertRepository.findActiveProductIdsByUserId(ownerId));
        Set<Long> activePriceAlerts = Set.copyOf(priceDropAlertService.activeProductIds(ownerId));
        Map<Long, int[]> giftQuantities = giftReservationRepository
            .findActiveProductQuantitiesByShareLinkId(registry.getId()).stream()
            .collect(Collectors.toMap(
                row -> (Long) row[0],
                row -> new int[] {
                    Math.toIntExact(((Number) row[1]).longValue()),
                    Math.toIntExact(((Number) row[2]).longValue())
                }
            ));
        Map<Long, List<WishlistGiftPurchaseReportDTO>> purchaseReports = giftReservationRepository
            .findActivePurchasedElsewhereByRegistryId(registry.getId()).stream()
            .collect(Collectors.groupingBy(
                report -> report.getWishlistItem().getProduct().getId(),
                Collectors.mapping(this::toPurchaseReport, Collectors.toList())
            ));
        Map<Long, List<WishlistGiftThankYouDTO>> thankYouEntries = giftReservationRepository
            .findActivePurchasedByRegistryId(registry.getId()).stream()
            .collect(Collectors.groupingBy(
                purchase -> purchase.getWishlistItem().getProduct().getId(),
                Collectors.mapping(this::toThankYouEntry, Collectors.toList())
            ));
        Map<Long, Long> variantStock = items.isEmpty() ? Map.of() : productRepository.summarizeVariants(
            items.stream().map(item -> item.getProduct().getId()).toList()
        ).stream().collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[2]).longValue()));
        return items.stream()
            .map(item -> new WishlistItemResponseDTO(
                item,
                activeAlerts.contains(item.getProduct().getId()),
                activePriceAlerts.contains(item.getProduct().getId()),
                giftQuantities.getOrDefault(item.getProduct().getId(), new int[] {0, 0})[0],
                giftQuantities.getOrDefault(item.getProduct().getId(), new int[] {0, 0})[1],
                purchaseReports.getOrDefault(item.getProduct().getId(), List.of()),
                thankYouEntries.getOrDefault(item.getProduct().getId(), List.of()),
                stockTotal(item.getProduct(), variantStock.getOrDefault(item.getProduct().getId(), 0L))))
            .toList();
    }

    @Transactional
    public WishlistItemResponseDTO updateGiftThankYou(
        Authentication auth,
        Long productId,
        Long purchaseId,
        WishlistGiftThankYouRequestDTO request,
        Long registryId
    ) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        WishlistGiftReservation purchase = giftReservationRepository
            .findActivePurchasedByRegistryIdAndProductIdForUpdate(registry.getId(), productId, purchaseId)
            .orElseThrow(() -> new ResourceNotFoundException("Purchased gift not found."));
        boolean thanked = Boolean.TRUE.equals(request.thanked());
        String note = thanked && request.note() != null ? request.note().strip() : null;
        if (note != null && note.isEmpty()) note = null;
        if (purchase.isThanked() != thanked || !Objects.equals(purchase.getThankYouNote(), note)) {
            purchase.setThanked(thanked);
            purchase.setThankYouNote(note);
            giftReservationRepository.save(purchase);
            String productName = purchase.getWishlistItem().getProduct().getName();
            registryActivity.record(
                registry,
                user,
                "THANK_YOU_UPDATED",
                (thanked ? "Marked \"" : "Reopened \"") + productName
                    + "\" gift as " + (thanked ? "thanked." : "awaiting thanks.")
            );
        }
        return wishlistRepository.findByRegistryIdAndProductId(registry.getId(), productId)
            .map(item -> toResponse(
                item,
                alertRepository.findByUserIdAndProductId(registry.getUser().getId(), productId)
                    .map(StockAlertSubscription::isActive).orElse(false),
                priceDropAlertService.isActive(registry.getUser().getId(), productId),
                giftReservedQuantity(registry.getId(), productId)
            ))
            .orElseThrow(() -> new ResourceNotFoundException("Wishlist item not found."));
    }

    @Transactional
    public WishlistItemResponseDTO addProduct(Authentication auth, Long productId, Long registryId) {
        User user = resolveUser(auth);
        Product product = findProductOrThrow(productId);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        User owner = registry.getUser();
        var existingItem = wishlistRepository.findByRegistryIdAndProductId(registry.getId(), productId);
        WishlistItem item = existingItem.orElseGet(() -> {
            WishlistItem newItem = new WishlistItem();
            newItem.setUser(owner);
            newItem.setRegistry(registry);
            newItem.setProduct(product);
            return wishlistRepository.save(newItem);
        });
        if (existingItem.isEmpty()) {
            registryActivity.record(
                registry,
                user,
                "ITEM_ADDED",
                "Added \"" + product.getName() + "\" to the registry."
            );
        }
        boolean notify = alertRepository.findByUserIdAndProductId(owner.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notify,
            priceDropAlertService.isActive(owner.getId(), productId),
            giftReservedQuantity(registry.getId(), productId)
        );
    }

    @Transactional
    public void removeProduct(Authentication auth, Long productId, Long registryId) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        Long ownerId = registry.getUser().getId();
        WishlistItem item = wishlistRepository.findByRegistryIdAndProductIdForUpdate(
            registry.getId(),
            productId
        ).orElse(null);
        List<WishlistGiftReservation> reservations =
            giftReservationRepository.findAllByRegistryIdAndProductId(registry.getId(), productId);
        if (reservations.stream().anyMatch(reservation ->
            reservation.getOrderId() != null || reservation.isPurchased())) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "A gift reservation in checkout or already purchased cannot be removed."
            );
        }
        giftReservationRepository.deleteAll(reservations);
        giftReservationRepository.flush();
        wishlistRepository.deleteByRegistryIdAndProductId(registry.getId(), productId);
        if (item != null) {
            registryActivity.record(
                registry,
                user,
                "ITEM_REMOVED",
                "Removed \"" + item.getProduct().getName() + "\" from the registry."
            );
        }
        if (!wishlistRepository.existsByUserIdAndProductId(ownerId, productId)) {
            alertRepository.findByUserIdAndProductId(ownerId, productId).ifPresent(subscription -> {
                subscription.setActive(false);
                alertRepository.save(subscription);
            });
            priceDropAlertService.cancelAlert(ownerId, productId);
        }
    }

    @Transactional
    public WishlistItemResponseDTO clearGiftReservation(
        Authentication auth,
        Long productId,
        Long registryId
    ) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        Long ownerId = registry.getUser().getId();
        WishlistItem item = wishlistRepository
            .findByRegistryIdAndProductIdForUpdate(registry.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        List<WishlistGiftReservation> reservations =
            giftReservationRepository.findActiveByRegistryIdAndProductIdForUpdate(registry.getId(), productId);
        reservations.forEach(reservation -> reservation.setActive(false));
        giftReservationRepository.saveAll(reservations);
        boolean notifyStock = alertRepository.findByUserIdAndProductId(ownerId, productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(ownerId, productId),
            giftReservedQuantity(registry.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO removePurchasedElsewhereReport(
        Authentication auth,
        Long productId,
        Long reportId,
        Long registryId
    ) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        Long ownerId = registry.getUser().getId();
        WishlistItem item = wishlistRepository
            .findByRegistryIdAndProductIdForUpdate(registry.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        WishlistGiftReservation report = giftReservationRepository
            .findActivePurchasedElsewhereByRegistryIdAndProductIdForUpdate(
                registry.getId(),
                productId,
                reportId
            )
            .orElseThrow(() -> new ResourceNotFoundException("Purchased-elsewhere report not found."));
        report.setActive(false);
        giftReservationRepository.save(report);
        boolean notifyStock = alertRepository.findByUserIdAndProductId(ownerId, productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(ownerId, productId),
            giftReservedQuantity(registry.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO setGiftQuantity(
        Authentication auth,
        Long productId,
        WishlistGiftQuantityRequestDTO request,
        Long registryId
    ) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        Long ownerId = registry.getUser().getId();
        WishlistItem item = wishlistRepository
            .findByRegistryIdAndProductIdForUpdate(registry.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        int reservedQuantity = giftReservedQuantity(registry.getId(), productId);
        int purchasedQuantity = giftPurchasedQuantity(registry.getId(), productId);
        if (request.desiredQuantity() < reservedQuantity + purchasedQuantity) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Desired quantity cannot be lower than the quantity already reserved or purchased."
            );
        }
        boolean changed = item.getDesiredGiftQuantity() != request.desiredQuantity();
        item.setDesiredGiftQuantity(request.desiredQuantity());
        wishlistRepository.save(item);
        if (changed) {
            registryActivity.record(
                registry,
                user,
                "GIFT_QUANTITY_UPDATED",
                "Updated the desired quantity for \"" + item.getProduct().getName() + "\"."
            );
        }
        boolean notifyStock = alertRepository.findByUserIdAndProductId(ownerId, productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(ownerId, productId),
            reservedQuantity
        );
    }

    @Transactional
    public WishlistItemResponseDTO setPriority(
        Authentication auth,
        Long productId,
        WishlistPriorityRequestDTO request,
        Long registryId
    ) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        Long ownerId = registry.getUser().getId();
        WishlistItem item = wishlistRepository
            .findByRegistryIdAndProductIdForUpdate(registry.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        boolean changed = item.getPriority() != request.priority();
        item.setPriority(request.priority());
        wishlistRepository.save(item);
        if (changed) {
            registryActivity.record(
                registry,
                user,
                "GIFT_PRIORITY_UPDATED",
                "Updated the gift priority for \"" + item.getProduct().getName() + "\"."
            );
        }
        boolean notifyStock = alertRepository.findByUserIdAndProductId(ownerId, productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(ownerId, productId),
            giftReservedQuantity(registry.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO setGiftNote(
        Authentication auth,
        Long productId,
        WishlistGiftNoteRequestDTO request,
        Long registryId
    ) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        Long ownerId = registry.getUser().getId();
        WishlistItem item = wishlistRepository
            .findByRegistryIdAndProductIdForUpdate(registry.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        String giftNote = request.giftNote();
            String normalizedGiftNote = giftNote == null || giftNote.isBlank() ? null : giftNote.strip();
            boolean changed = !Objects.equals(item.getGiftNote(), normalizedGiftNote);
            item.setGiftNote(normalizedGiftNote);
        wishlistRepository.save(item);
            if (changed) {
                registryActivity.record(
                    registry,
                    user,
                    "GIFT_NOTE_UPDATED",
                    "Updated the gift preference for \"" + item.getProduct().getName() + "\"."
                );
            }
        boolean notifyStock = alertRepository.findByUserIdAndProductId(ownerId, productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(ownerId, productId),
            giftReservedQuantity(registry.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO setGiftCategory(
        Authentication auth,
        Long productId,
        WishlistGiftCategoryRequestDTO request,
        Long registryId
    ) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        Long ownerId = registry.getUser().getId();
        WishlistItem item = wishlistRepository
            .findByRegistryIdAndProductIdForUpdate(registry.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        String giftCategory = request.giftCategory();
            String normalizedGiftCategory = giftCategory == null || giftCategory.isBlank()
                ? null
                : giftCategory.strip();
            boolean changed = !Objects.equals(item.getGiftCategory(), normalizedGiftCategory);
            item.setGiftCategory(normalizedGiftCategory);
        wishlistRepository.save(item);
            if (changed) {
                registryActivity.record(
                    registry,
                    user,
                    "GIFT_CATEGORY_UPDATED",
                    "Updated the category for \"" + item.getProduct().getName() + "\"."
                );
            }
        boolean notifyStock = alertRepository.findByUserIdAndProductId(ownerId, productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(ownerId, productId),
            giftReservedQuantity(registry.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO setStockAlert(
        Authentication auth,
        Long productId,
        StockAlertRequestDTO request,
        Long registryId
    ) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        if (!registryAccess.isOwner(registry, user.getId())) {
            throw new AccessDeniedException("Only the registry owner can manage account alerts.");
        }
        User owner = registry.getUser();
        Product product = productRepository.findByIdForUpdate(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        if (product.getParentProduct() != null) throw new ResourceNotFoundException("Product not found with id: " + productId);

        WishlistItem item = wishlistRepository.findByRegistryIdAndProductId(registry.getId(), productId)
            .orElse(null);
        if (Boolean.TRUE.equals(request.notifyWhenAvailable()) && (product.getStockQuantity() > 0
            || !productRepository.findAvailableVariantsForUpdate(productId).isEmpty())) {
            throw new IllegalArgumentException("This product is already in stock; no alert is needed");
        }
        if (item == null && !Boolean.TRUE.equals(request.notifyWhenAvailable())) {
            throw new ResourceNotFoundException("Wishlist item not found for product id: " + productId);
        }
        if (item == null) {
            item = new WishlistItem();
            item.setUser(owner);
            item.setRegistry(registry);
            item.setProduct(product);
            item = wishlistRepository.save(item);
            registryActivity.record(
                registry,
                user,
                "ITEM_ADDED",
                "Added \"" + product.getName() + "\" to the registry."
            );
        }

        StockAlertSubscription subscription = alertRepository
            .findByUserIdAndProductId(owner.getId(), productId)
            .orElse(null);
        if (Boolean.TRUE.equals(request.notifyWhenAvailable())) {
            if (subscription == null) {
                subscription = new StockAlertSubscription();
                subscription.setUser(owner);
                subscription.setProduct(product);
                subscription.setActive(true);
            } else if (!subscription.isActive()) {
                subscription.setNotificationGeneration(subscription.getNotificationGeneration() + 1);
                subscription.setActive(true);
            }
        } else if (subscription != null) {
            subscription.setActive(false);
        }
        if (subscription != null) alertRepository.save(subscription);

        boolean notify = subscription != null && subscription.isActive();
        return toResponse(
            item,
            notify,
            priceDropAlertService.isActive(owner.getId(), productId),
            giftReservedQuantity(registry.getId(), productId)
        );
    }

    public VariantStockAlertStatusDTO getVariantStockAlert(
        Authentication auth,
        Long productId,
        Long variantId
    ) {
        User user = resolveUser(auth);
        findVariantForRoot(productId, variantId);
        boolean active = alertRepository.findByUserIdAndProductId(user.getId(), variantId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return new VariantStockAlertStatusDTO(variantId, active);
    }

    @Transactional
    public VariantStockAlertStatusDTO setVariantStockAlert(
        Authentication auth,
        Long productId,
        Long variantId,
        StockAlertRequestDTO request
    ) {
        User user = resolveUser(auth);
        Product root = productRepository.findByIdForUpdate(productId)
            .filter(product -> product.getParentProduct() == null)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        Product variant = productRepository.findByIdForUpdate(variantId)
            .filter(product -> product.getParentProduct() != null
                && product.getParentProduct().getId().equals(root.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("Variant not found."));
        boolean notify = Boolean.TRUE.equals(request.notifyWhenAvailable());
        if (notify && variant.getStockQuantity() > 0) {
            throw new IllegalArgumentException("This option is already in stock; no alert is needed.");
        }

        StockAlertSubscription subscription = alertRepository
            .findByUserIdAndProductId(user.getId(), variantId)
            .orElse(null);
        if (notify) {
            if (subscription == null) {
                subscription = new StockAlertSubscription();
                subscription.setUser(user);
                subscription.setProduct(variant);
            } else if (!subscription.isActive()) {
                subscription.setNotificationGeneration(subscription.getNotificationGeneration() + 1);
            }
            subscription.setActive(true);
            alertRepository.save(subscription);
        } else if (subscription != null && subscription.isActive()) {
            subscription.setActive(false);
            alertRepository.save(subscription);
        }
        return new VariantStockAlertStatusDTO(variantId, notify);
    }

    public VariantPriceDropAlertStatusDTO getVariantPriceDropAlert(
        Authentication auth,
        Long productId,
        Long variantId
    ) {
        User user = resolveUser(auth);
        findVariantForRoot(productId, variantId);
        return new VariantPriceDropAlertStatusDTO(
            variantId,
            priceDropAlertService.isActive(user.getId(), variantId)
        );
    }

    @Transactional
    public VariantPriceDropAlertStatusDTO setVariantPriceDropAlert(
        Authentication auth,
        Long productId,
        Long variantId,
        PriceDropAlertRequestDTO request
    ) {
        User user = resolveUser(auth);
        Product root = productRepository.findByIdForUpdate(productId)
            .filter(product -> product.getParentProduct() == null)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        Product variant = productRepository.findByIdForUpdate(variantId)
            .filter(product -> product.getParentProduct() != null
                && product.getParentProduct().getId().equals(root.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("Variant not found."));
        boolean notify = priceDropAlertService.setAlert(
            user,
            variant,
            Boolean.TRUE.equals(request.notifyOnPriceDrop())
        );
        return new VariantPriceDropAlertStatusDTO(variantId, notify);
    }

    private void findVariantForRoot(Long productId, Long variantId) {
        Product root = productRepository.findById(productId)
            .filter(product -> product.getParentProduct() == null)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        productRepository.findById(variantId)
            .filter(product -> product.getParentProduct() != null
                && product.getParentProduct().getId().equals(root.getId()))
            .orElseThrow(() -> new ResourceNotFoundException("Variant not found."));
    }

    @Transactional
    public WishlistItemResponseDTO setPriceDropAlert(
        Authentication auth,
        Long productId,
        PriceDropAlertRequestDTO request,
        Long registryId
    ) {
        User user = resolveUser(auth);
        WishlistShareLink registry = resolveRegistryForUpdate(user, registryId);
        if (!registryAccess.isOwner(registry, user.getId())) {
            throw new AccessDeniedException("Only the registry owner can manage account alerts.");
        }
        User owner = registry.getUser();
        Product product = productRepository.findByIdForUpdate(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        if (product.getParentProduct() != null) {
            throw new ResourceNotFoundException("Product not found with id: " + productId);
        }

        WishlistItem item = wishlistRepository.findByRegistryIdAndProductId(registry.getId(), productId)
            .orElse(null);
        if (item == null && !Boolean.TRUE.equals(request.notifyOnPriceDrop())) {
            throw new ResourceNotFoundException("Wishlist item not found for product id: " + productId);
        }
        if (item == null) {
            item = new WishlistItem();
            item.setUser(owner);
            item.setRegistry(registry);
            item.setProduct(product);
            item = wishlistRepository.save(item);
            registryActivity.record(
                registry,
                user,
                "ITEM_ADDED",
                "Added \"" + product.getName() + "\" to the registry."
            );
        }
        boolean notifyStock = alertRepository.findByUserIdAndProductId(owner.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        boolean notifyPrice = priceDropAlertService.setAlert(owner, product, request.notifyOnPriceDrop());
        return toResponse(item, notifyStock, notifyPrice, giftReservedQuantity(registry.getId(), productId));
    }

    private Product findProductOrThrow(Long productId) {
        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        if (product.getParentProduct() != null) throw new ResourceNotFoundException("Product not found with id: " + productId);
        return product;
    }

    private WishlistItemResponseDTO toResponse(
        WishlistItem item,
        boolean notifyWhenAvailable,
        boolean notifyOnPriceDrop,
        int giftReservedQuantity
    ) {
        return toResponse(
            item,
            notifyWhenAvailable,
            notifyOnPriceDrop,
            giftReservedQuantity,
            giftPurchasedQuantity(item.getRegistry().getId(), item.getProduct().getId())
        );
    }

    private WishlistItemResponseDTO toResponse(
        WishlistItem item,
        boolean notifyWhenAvailable,
        boolean notifyOnPriceDrop,
        int giftReservedQuantity,
        int giftPurchasedQuantity
    ) {
        List<Object[]> stats = productRepository.summarizeVariants(List.of(item.getProduct().getId()));
        long stock = stats.isEmpty() ? 0 : ((Number) stats.get(0)[2]).longValue();
        List<WishlistGiftPurchaseReportDTO> purchaseReports = giftReservationRepository
            .findActivePurchasedElsewhereByRegistryIdAndProductId(
                item.getRegistry().getId(),
                item.getProduct().getId()
            ).stream()
            .map(this::toPurchaseReport)
            .toList();
        return new WishlistItemResponseDTO(
            item,
            notifyWhenAvailable,
            notifyOnPriceDrop,
            giftReservedQuantity,
            giftPurchasedQuantity,
            purchaseReports,
            giftThankYouEntries(item.getRegistry().getId(), item.getProduct().getId()),
            stockTotal(item.getProduct(), stock)
        );
    }

    private List<WishlistGiftThankYouDTO> giftThankYouEntries(Long registryId, Long productId) {
        return giftReservationRepository
            .findActivePurchasedByRegistryIdAndProductId(registryId, productId).stream()
            .map(this::toThankYouEntry)
            .toList();
    }

    private WishlistGiftThankYouDTO toThankYouEntry(WishlistGiftReservation purchase) {
        return new WishlistGiftThankYouDTO(
            purchase.getId(),
            purchase.getQuantity(),
            purchase.isThanked(),
            purchase.getThankYouNote()
        );
    }

    private WishlistGiftPurchaseReportDTO toPurchaseReport(WishlistGiftReservation report) {
        return new WishlistGiftPurchaseReportDTO(
            report.getId(),
            report.getQuantity(),
            report.getCreatedAt()
        );
    }

    private int giftReservedQuantity(Long registryId, Long productId) {
        return Math.toIntExact(
            giftReservationRepository.sumActiveQuantityByRegistryIdAndProductId(registryId, productId)
        );
    }

    private int giftPurchasedQuantity(Long registryId, Long productId) {
        return Math.toIntExact(
            giftReservationRepository.sumPurchasedQuantityByRegistryIdAndProductId(registryId, productId)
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
        WishlistShareLink defaultRegistry = shareRepository.findDefaultByUserIdForUpdate(user.getId())
            .orElse(null);
        if (defaultRegistry != null) return defaultRegistry;
        User lockedUser = userRepository.findByIdForUpdate(user.getId())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
        return shareRepository.findDefaultByUserIdForUpdate(lockedUser.getId())
            .orElseGet(() -> {
                WishlistShareLink registry = new WishlistShareLink();
                registry.setUser(lockedUser);
                registry.setRegistryName("My Registry");
                registry.setDefaultRegistry(true);
                registry.setActive(false);
                registry.setTokenHash(GuestOrderService.hash(UUID.randomUUID().toString()));
                return shareRepository.save(registry);
            });
    }

    private int stockTotal(Product product, long variantStock) {
        return (int) Math.min(Integer.MAX_VALUE, product.getStockQuantity() + variantStock);
    }
    private User resolveUser(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return userRepository.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }
}
