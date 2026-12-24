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
        where item.registry.id = :registryId
        """)
    Long sumDesiredGiftQuantityByRegistryId(@Param("registryId") Long registryId);

    List<WishlistItem> findAllByRegistryIdOrderByCreatedAtDesc(Long registryId);
    Optional<WishlistItem> findByRegistryIdAndProductId(Long registryId, Long productId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select item from WishlistItem item
        where item.registry.id = :registryId and item.product.id = :productId
        """)
    Optional<WishlistItem> findByRegistryIdAndProductIdForUpdate(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId
    );
    void deleteByRegistryIdAndProductId(Long registryId, Long productId);
    boolean existsByUserIdAndProductId(Long userId, Long productId);

}
