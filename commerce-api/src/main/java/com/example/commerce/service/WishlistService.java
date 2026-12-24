package com.example.commerce.service;

import com.example.commerce.dto.PriceDropAlertRequestDTO;
import com.example.commerce.dto.StockAlertRequestDTO;
import com.example.commerce.dto.WishlistGiftQuantityRequestDTO;
import com.example.commerce.dto.WishlistGiftNoteRequestDTO;
import com.example.commerce.dto.WishlistGiftCategoryRequestDTO;
import com.example.commerce.dto.WishlistItemResponseDTO;
import com.example.commerce.dto.WishlistGiftPurchaseReportDTO;
import com.example.commerce.dto.WishlistPriorityRequestDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.StockAlertSubscription;
import com.example.commerce.entity.User;
import com.example.commerce.entity.WishlistGiftReservation;
import com.example.commerce.entity.WishlistItem;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.WishlistGiftReservationRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.repository.WishlistItemRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    public WishlistService(
        WishlistItemRepository wishlistRepository,
        StockAlertSubscriptionRepository alertRepository,
        ProductRepository productRepository,
        UserRepository userRepository,
        PriceDropAlertService priceDropAlertService,
        WishlistGiftReservationRepository giftReservationRepository
    ) {
        this.wishlistRepository = wishlistRepository;
        this.alertRepository = alertRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.priceDropAlertService = priceDropAlertService;
        this.giftReservationRepository = giftReservationRepository;
    }

    public List<WishlistItemResponseDTO> getWishlist(Authentication auth) {
        User user = resolveUser(auth);
        List<WishlistItem> items = wishlistRepository.findAllByUserIdOrderByCreatedAtDesc(user.getId());
        Set<Long> activeAlerts = Set.copyOf(alertRepository.findActiveProductIdsByUserId(user.getId()));
        Set<Long> activePriceAlerts = Set.copyOf(priceDropAlertService.activeProductIds(user.getId()));
        Map<Long, int[]> giftQuantities = giftReservationRepository
            .findActiveQuantitiesByUserId(user.getId()).stream()
            .collect(Collectors.toMap(
                row -> (Long) row[0],
                row -> new int[] {
                    Math.toIntExact(((Number) row[1]).longValue()),
                    Math.toIntExact(((Number) row[2]).longValue())
                }
            ));
        Map<Long, List<WishlistGiftPurchaseReportDTO>> purchaseReports = giftReservationRepository
            .findActivePurchasedElsewhereByUserId(user.getId()).stream()
            .collect(Collectors.groupingBy(
                report -> report.getWishlistItem().getProduct().getId(),
                Collectors.mapping(this::toPurchaseReport, Collectors.toList())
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
                stockTotal(item.getProduct(), variantStock.getOrDefault(item.getProduct().getId(), 0L))))
            .toList();
    }

    @Transactional
    public WishlistItemResponseDTO addProduct(Authentication auth, Long productId) {
        User user = resolveUser(auth);
        Product product = findProductOrThrow(productId);
        WishlistItem item = wishlistRepository.findByUserIdAndProductId(user.getId(), productId)
            .orElseGet(() -> {
                WishlistItem newItem = new WishlistItem();
                newItem.setUser(user);
                newItem.setProduct(product);
                return wishlistRepository.save(newItem);
            });
        boolean notify = alertRepository.findByUserIdAndProductId(user.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notify,
            priceDropAlertService.isActive(user.getId(), productId),
            giftReservedQuantity(user.getId(), productId)
        );
    }

    @Transactional
    public void removeProduct(Authentication auth, Long productId) {
        User user = resolveUser(auth);
        wishlistRepository.findByUserIdAndProductIdForUpdate(user.getId(), productId);
        List<WishlistGiftReservation> reservations =
            giftReservationRepository.findAllByUserIdAndProductId(user.getId(), productId);
        if (reservations.stream().anyMatch(reservation ->
            reservation.getOrderId() != null || reservation.isPurchased())) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "A gift reservation in checkout or already purchased cannot be removed."
            );
        }
        giftReservationRepository.deleteAll(reservations);
        giftReservationRepository.flush();
        alertRepository.findByUserIdAndProductId(user.getId(), productId).ifPresent(subscription -> {
            subscription.setActive(false);
            alertRepository.save(subscription);
        });
        priceDropAlertService.cancelAlert(user.getId(), productId);
        wishlistRepository.deleteByUserIdAndProductId(user.getId(), productId);
    }

    @Transactional
    public WishlistItemResponseDTO clearGiftReservation(Authentication auth, Long productId) {
        User user = resolveUser(auth);
        WishlistItem item = wishlistRepository
            .findByUserIdAndProductIdForUpdate(user.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        List<WishlistGiftReservation> reservations =
            giftReservationRepository.findActiveByUserIdAndProductIdForUpdate(user.getId(), productId);
        reservations.forEach(reservation -> reservation.setActive(false));
        giftReservationRepository.saveAll(reservations);
        boolean notifyStock = alertRepository.findByUserIdAndProductId(user.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(user.getId(), productId),
            giftReservedQuantity(user.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO removePurchasedElsewhereReport(
        Authentication auth,
        Long productId,
        Long reportId
    ) {
        User user = resolveUser(auth);
        WishlistItem item = wishlistRepository
            .findByUserIdAndProductIdForUpdate(user.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        WishlistGiftReservation report = giftReservationRepository
            .findActivePurchasedElsewhereByUserIdAndProductIdForUpdate(
                user.getId(),
                productId,
                reportId
            )
            .orElseThrow(() -> new ResourceNotFoundException("Purchased-elsewhere report not found."));
        report.setActive(false);
        giftReservationRepository.save(report);
        boolean notifyStock = alertRepository.findByUserIdAndProductId(user.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(user.getId(), productId),
            giftReservedQuantity(user.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO setGiftQuantity(
        Authentication auth,
        Long productId,
        WishlistGiftQuantityRequestDTO request
    ) {
        User user = resolveUser(auth);
        WishlistItem item = wishlistRepository
            .findByUserIdAndProductIdForUpdate(user.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        int reservedQuantity = giftReservedQuantity(user.getId(), productId);
        int purchasedQuantity = giftPurchasedQuantity(user.getId(), productId);
        if (request.desiredQuantity() < reservedQuantity + purchasedQuantity) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Desired quantity cannot be lower than the quantity already reserved or purchased."
            );
        }
        item.setDesiredGiftQuantity(request.desiredQuantity());
        wishlistRepository.save(item);
        boolean notifyStock = alertRepository.findByUserIdAndProductId(user.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(user.getId(), productId),
            reservedQuantity
        );
    }

    @Transactional
    public WishlistItemResponseDTO setPriority(
        Authentication auth,
        Long productId,
        WishlistPriorityRequestDTO request
    ) {
        User user = resolveUser(auth);
        WishlistItem item = wishlistRepository
            .findByUserIdAndProductIdForUpdate(user.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        item.setPriority(request.priority());
        wishlistRepository.save(item);
        boolean notifyStock = alertRepository.findByUserIdAndProductId(user.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(user.getId(), productId),
            giftReservedQuantity(user.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO setGiftNote(
        Authentication auth,
        Long productId,
        WishlistGiftNoteRequestDTO request
    ) {
        User user = resolveUser(auth);
        WishlistItem item = wishlistRepository
            .findByUserIdAndProductIdForUpdate(user.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        String giftNote = request.giftNote();
        item.setGiftNote(giftNote == null || giftNote.isBlank() ? null : giftNote.strip());
        wishlistRepository.save(item);
        boolean notifyStock = alertRepository.findByUserIdAndProductId(user.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(user.getId(), productId),
            giftReservedQuantity(user.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO setGiftCategory(
        Authentication auth,
        Long productId,
        WishlistGiftCategoryRequestDTO request
    ) {
        User user = resolveUser(auth);
        WishlistItem item = wishlistRepository
            .findByUserIdAndProductIdForUpdate(user.getId(), productId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Wishlist item not found for product id: " + productId
            ));
        String giftCategory = request.giftCategory();
        item.setGiftCategory(
            giftCategory == null || giftCategory.isBlank() ? null : giftCategory.strip()
        );
        wishlistRepository.save(item);
        boolean notifyStock = alertRepository.findByUserIdAndProductId(user.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        return toResponse(
            item,
            notifyStock,
            priceDropAlertService.isActive(user.getId(), productId),
            giftReservedQuantity(user.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO setStockAlert(
        Authentication auth,
        Long productId,
        StockAlertRequestDTO request
    ) {
        User user = resolveUser(auth);
        Product product = productRepository.findByIdForUpdate(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        if (product.getParentProduct() != null) throw new ResourceNotFoundException("Product not found with id: " + productId);

        WishlistItem item = wishlistRepository.findByUserIdAndProductId(user.getId(), productId)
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
            item.setUser(user);
            item.setProduct(product);
            item = wishlistRepository.save(item);
        }

        StockAlertSubscription subscription = alertRepository
            .findByUserIdAndProductId(user.getId(), productId)
            .orElse(null);
        if (Boolean.TRUE.equals(request.notifyWhenAvailable())) {
            if (subscription == null) {
                subscription = new StockAlertSubscription();
                subscription.setUser(user);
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
            priceDropAlertService.isActive(user.getId(), productId),
            giftReservedQuantity(user.getId(), productId)
        );
    }

    @Transactional
    public WishlistItemResponseDTO setPriceDropAlert(
        Authentication auth,
        Long productId,
        PriceDropAlertRequestDTO request
    ) {
        User user = resolveUser(auth);
        Product product = productRepository.findByIdForUpdate(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        if (product.getParentProduct() != null) {
            throw new ResourceNotFoundException("Product not found with id: " + productId);
        }

        WishlistItem item = wishlistRepository.findByUserIdAndProductId(user.getId(), productId).orElse(null);
        if (item == null && !Boolean.TRUE.equals(request.notifyOnPriceDrop())) {
            throw new ResourceNotFoundException("Wishlist item not found for product id: " + productId);
        }
        if (item == null) {
            item = new WishlistItem();
            item.setUser(user);
            item.setProduct(product);
            item = wishlistRepository.save(item);
        }
        boolean notifyStock = alertRepository.findByUserIdAndProductId(user.getId(), productId)
            .map(StockAlertSubscription::isActive)
            .orElse(false);
        boolean notifyPrice = priceDropAlertService.setAlert(user, product, request.notifyOnPriceDrop());
        return toResponse(item, notifyStock, notifyPrice, giftReservedQuantity(user.getId(), productId));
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
            giftPurchasedQuantity(item.getUser().getId(), item.getProduct().getId())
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
            .findActivePurchasedElsewhereByUserIdAndProductId(
                item.getUser().getId(),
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
            stockTotal(item.getProduct(), stock)
        );
    }

    private WishlistGiftPurchaseReportDTO toPurchaseReport(WishlistGiftReservation report) {
        return new WishlistGiftPurchaseReportDTO(
            report.getId(),
            report.getQuantity(),
            report.getCreatedAt()
        );
    }

    private int giftReservedQuantity(Long userId, Long productId) {
        return Math.toIntExact(
            giftReservationRepository.sumActiveQuantityByUserIdAndProductId(userId, productId)
        );
    }

    private int giftPurchasedQuantity(Long userId, Long productId) {
        return Math.toIntExact(
            giftReservationRepository.sumPurchasedQuantityByUserIdAndProductId(userId, productId)
        );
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
