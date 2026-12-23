package com.example.commerce.service;

import com.example.commerce.dto.AdminProductReviewResponseDTO;
import com.example.commerce.dto.CreateProductReviewRequestDTO;
import com.example.commerce.dto.ModerateProductReviewRequestDTO;
import com.example.commerce.dto.ProductReviewResponseDTO;
import com.example.commerce.dto.ProductReviewsResponseDTO;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.ProductReview;
import com.example.commerce.entity.ProductReviewStatus;
import com.example.commerce.entity.ReviewModerationDecision;
import com.example.commerce.entity.User;
import com.example.commerce.exception.InvalidOrderStatusException;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderItemRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.ProductReviewRepository;
import com.example.commerce.repository.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductReviewService {

    private static final int PUBLIC_PAGE_SIZE = 20;
    private static final int MODERATION_PAGE_SIZE = 100;

    private final ProductRepository productRepository;
    private final OrderItemRepository orderItemRepository;
    private final ProductReviewRepository reviewRepository;
    private final UserRepository userRepository;

    public ProductReviewService(
        ProductRepository productRepository,
        OrderItemRepository orderItemRepository,
        ProductReviewRepository reviewRepository,
        UserRepository userRepository
    ) {
        this.productRepository = productRepository;
        this.orderItemRepository = orderItemRepository;
        this.reviewRepository = reviewRepository;
        this.userRepository = userRepository;
    }

    public ProductReviewsResponseDTO getApprovedReviews(Long productId) {
        var product = productRepository.findById(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        Long rootId = product.getParentProduct() == null ? productId : product.getParentProduct().getId();
        var page = reviewRepository.findByProductIdAndStatusOrderByCreatedAtDescIdDesc(
            rootId,
            ProductReviewStatus.APPROVED,
            PageRequest.of(0, PUBLIC_PAGE_SIZE)
        );
        List<ProductReviewResponseDTO> reviews = page.getContent().stream()
            .map(this::toPublicResponse)
            .toList();
        return new ProductReviewsResponseDTO(reviews, page.getTotalElements());
    }

    @Transactional
    public ProductReviewResponseDTO createReview(
        Long productId,
        CreateProductReviewRequestDTO request,
        Authentication auth
    ) {
        User user = resolveUser(auth);
        var product = productRepository.findById(productId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
        OrderItem orderItem = orderItemRepository.findByIdForUpdate(request.orderItemId())
            .orElseThrow(() -> new ResourceNotFoundException("Purchased order item not found."));

        var purchasedProduct = orderItem.getProduct();
        Long purchasedRootId = purchasedProduct.getParentProduct() == null
            ? purchasedProduct.getId() : purchasedProduct.getParentProduct().getId();
        Long rootId = product.getParentProduct() == null ? productId : product.getParentProduct().getId();
        if (!purchasedRootId.equals(rootId)
            || (product.getParentProduct() != null && !purchasedProduct.getId().equals(productId))) {
            throw new ResourceNotFoundException("Purchased order item not found for this product.");
        }
        if (orderItem.getOrder().getUser() == null
            || !orderItem.getOrder().getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You can only review items from your own orders.");
        }
        if (orderItem.getOrder().getStatus() != OrderStatus.DELIVERED
            || orderItem.getOrder().getDeliveredAt() == null) {
            throw new InvalidOrderStatusException("Only delivered purchases can be reviewed.");
        }
        if (reviewRepository.existsByOrderItemId(orderItem.getId())) {
            throw new InvalidOrderStatusException("A review already exists for this purchase.");
        }

        ProductReview review = new ProductReview();
        review.setProduct(product.getParentProduct() == null ? product : product.getParentProduct());
        review.setOrderItem(orderItem);
        review.setUser(user);
        review.setRating(request.rating());
        review.setReviewText(request.reviewText().trim());
        review.setStatus(ProductReviewStatus.PENDING);
        return toPublicResponse(reviewRepository.save(review));
    }

    public List<AdminProductReviewResponseDTO> getModeratableReviews(Authentication auth) {
        requireAdmin(auth);
        List<ProductReview> reviews = new ArrayList<>();
        reviews.addAll(reviewRepository.findByStatusOrderByCreatedAtAscIdAsc(
            ProductReviewStatus.PENDING,
            PageRequest.of(0, MODERATION_PAGE_SIZE)
        ).getContent());
        reviews.addAll(reviewRepository.findByStatusOrderByCreatedAtAscIdAsc(
            ProductReviewStatus.APPROVED,
            PageRequest.of(0, MODERATION_PAGE_SIZE)
        ).getContent());
        return reviews.stream()
            .sorted(Comparator.comparing(ProductReview::getCreatedAt).thenComparing(ProductReview::getId))
            .map(this::toAdminResponse)
            .toList();
    }

    @Transactional
    public AdminProductReviewResponseDTO moderateReview(
        Long reviewId,
        ModerateProductReviewRequestDTO request,
        Authentication auth
    ) {
        requireAdmin(auth);
        ProductReview review = reviewRepository.findByIdForUpdate(reviewId)
            .orElseThrow(() -> new ResourceNotFoundException("Review not found with id: " + reviewId));
        ProductReviewStatus decision = request.decision() == ReviewModerationDecision.APPROVE
            ? ProductReviewStatus.APPROVED
            : ProductReviewStatus.HIDDEN;

        if (review.getStatus() == decision) {
            return toAdminResponse(review);
        }
        if (decision == ProductReviewStatus.HIDDEN) {
            if (review.getStatus() != ProductReviewStatus.PENDING
                && review.getStatus() != ProductReviewStatus.APPROVED) {
                throw new InvalidOrderStatusException("Only pending or published reviews can be hidden.");
            }
        } else if (review.getStatus() != ProductReviewStatus.PENDING) {
            throw new InvalidOrderStatusException("Only pending reviews can be approved.");
        }
        review.setStatus(decision);
        review.setModeratedAt(Instant.now());
        return toAdminResponse(reviewRepository.save(review));
    }

    private User resolveUser(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return userRepository.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }

    private void requireAdmin(Authentication auth) {
        boolean isAdmin = auth != null && auth.getAuthorities().stream()
            .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        if (!isAdmin) throw new AccessDeniedException("Only administrators can moderate product reviews.");
    }

    private ProductReviewResponseDTO toPublicResponse(ProductReview review) {
        return new ProductReviewResponseDTO(
            review.getId(),
            review.getProduct().getId(),
            review.getRating(),
            review.getReviewText(),
            true,
            review.getCreatedAt()
        );
    }

    private AdminProductReviewResponseDTO toAdminResponse(ProductReview review) {
        return new AdminProductReviewResponseDTO(
            review.getId(),
            review.getProduct().getId(),
            review.getProduct().getName(),
            review.getOrderItem().getOrder().getId(),
            review.getOrderItem().getOrder().getOrderNumber(),
            review.getRating(),
            review.getReviewText(),
            review.getStatus(),
            review.getCreatedAt(),
            review.getModeratedAt()
        );
    }
}
