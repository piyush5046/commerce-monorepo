package com.example.commerce.repository;

import com.example.commerce.entity.WishlistItem;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistItemRepository extends JpaRepository<WishlistItem, Long> {

    @Query("""
        select coalesce(sum(item.desiredGiftQuantity), 0)
        from WishlistItem item
        where item.user.id = :userId
        """)
    Long sumDesiredGiftQuantityByUserId(@Param("userId") Long userId);

    List<WishlistItem> findAllByUserIdOrderByCreatedAtDesc(Long userId);
    Optional<WishlistItem> findByUserIdAndProductId(Long userId, Long productId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select item from WishlistItem item
        where item.user.id = :userId and item.product.id = :productId
        """)
    Optional<WishlistItem> findByUserIdAndProductIdForUpdate(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );
    void deleteByUserIdAndProductId(Long userId, Long productId);
}
