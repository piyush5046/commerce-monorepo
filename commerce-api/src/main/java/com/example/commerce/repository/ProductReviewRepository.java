package com.example.commerce.repository;

import com.example.commerce.entity.ProductReview;
import com.example.commerce.entity.ProductReviewStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductReviewRepository extends JpaRepository<ProductReview, Long> {

    boolean existsByOrderItemId(Long orderItemId);

    @Query("select review.orderItem.id from ProductReview review where review.orderItem.id in :orderItemIds")
    List<Long> findReviewedOrderItemIds(@Param("orderItemIds") List<Long> orderItemIds);

    @EntityGraph(attributePaths = {"product"})
    Page<ProductReview> findByProductIdAndStatusOrderByCreatedAtDescIdDesc(
        Long productId,
        ProductReviewStatus status,
        Pageable pageable
    );

    @EntityGraph(attributePaths = {"product", "orderItem", "orderItem.order"})
    Page<ProductReview> findByStatusOrderByCreatedAtAscIdAsc(
        ProductReviewStatus status,
        Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"product", "orderItem", "orderItem.order"})
    @Query("select review from ProductReview review where review.id = :id")
    Optional<ProductReview> findByIdForUpdate(@Param("id") Long id);

    @Query("""
        select review.product.id as productId,
               avg(review.rating) as averageRating,
               count(review.id) as reviewCount
        from ProductReview review
        where review.status = :status and review.product.id in :productIds
        group by review.product.id
        """)
    List<RatingSummary> summarizeByProductIds(
        @Param("status") ProductReviewStatus status,
        @Param("productIds") List<Long> productIds
    );

    interface RatingSummary {
        Long getProductId();
        Double getAverageRating();
        Long getReviewCount();
    }
}
