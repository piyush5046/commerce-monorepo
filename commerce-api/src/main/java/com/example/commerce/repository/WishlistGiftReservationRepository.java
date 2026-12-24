package com.example.commerce.repository;

import com.example.commerce.entity.WishlistGiftReservation;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistGiftReservationRepository extends JpaRepository<WishlistGiftReservation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.tokenHash = :tokenHash and reservation.active = true
        """)
    Optional<WishlistGiftReservation> findActiveByTokenHashForUpdate(
        @Param("tokenHash") String tokenHash
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.tokenHash = :tokenHash
        """)
    Optional<WishlistGiftReservation> findByTokenHashForUpdate(
        @Param("tokenHash") String tokenHash
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = false
        """)
    List<WishlistGiftReservation> findActiveByUserIdAndProductIdForUpdate(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );

    @Query("""
        select reservation.wishlistItem.id,
          sum(case when reservation.purchased = false then reservation.quantity else 0 end),
          sum(case when reservation.purchased = true then reservation.quantity else 0 end)
        from WishlistGiftReservation reservation
        where reservation.shareLink.id = :shareLinkId
          and reservation.active = true
          and (reservation.orderId is not null or reservation.purchased = true
            or reservation.expiresAt > CURRENT_TIMESTAMP)
        group by reservation.wishlistItem.id
        """)
    List<Object[]> findActiveQuantitiesByShareLinkId(@Param("shareLinkId") Long shareLinkId);

    @Query("""
        select reservation.wishlistItem.product.id,
          sum(case when reservation.purchased = false then reservation.quantity else 0 end),
          sum(case when reservation.purchased = true then reservation.quantity else 0 end)
        from WishlistGiftReservation reservation
        where reservation.shareLink.id = :shareLinkId
          and reservation.active = true
          and (reservation.orderId is not null or reservation.purchased = true
            or reservation.expiresAt > CURRENT_TIMESTAMP)
        group by reservation.wishlistItem.product.id
        """)
    List<Object[]> findActiveProductQuantitiesByShareLinkId(@Param("shareLinkId") Long shareLinkId);

    @Query("""
        select reservation.wishlistItem.product.id,
          sum(case when reservation.purchased = false then reservation.quantity else 0 end),
          sum(case when reservation.purchased = true then reservation.quantity else 0 end)
        from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.active = true
          and (reservation.orderId is not null or reservation.purchased = true
            or reservation.expiresAt > CURRENT_TIMESTAMP)
        group by reservation.wishlistItem.product.id
        """)
    List<Object[]> findActiveQuantitiesByUserId(@Param("userId") Long userId);

    @Query("""
        select coalesce(sum(reservation.quantity), 0)
        from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and (reservation.orderId is not null or reservation.purchased = true
            or reservation.expiresAt > CURRENT_TIMESTAMP)
          and reservation.purchased = false
        """)
    Long sumActiveQuantityByUserIdAndProductId(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );

    @Query("""
        select coalesce(sum(reservation.quantity), 0)
        from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.purchased = true
        """)
    Long sumPurchasedQuantityByUserIdAndProductId(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = false
        """)
    List<WishlistGiftReservation> findActiveByRegistryIdAndProductIdForUpdate(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId
    );

    @Query("""
        select coalesce(sum(reservation.quantity), 0)
        from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and (reservation.orderId is not null or reservation.expiresAt > CURRENT_TIMESTAMP)
          and reservation.purchased = false
        """)
    Long sumActiveQuantityByRegistryIdAndProductId(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId
    );

    @Query("""
        select coalesce(sum(reservation.quantity), 0)
        from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.purchased = true
        """)
    Long sumPurchasedQuantityByRegistryIdAndProductId(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId
    );

    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = true
        order by reservation.createdAt desc
        """)
    List<WishlistGiftReservation> findActivePurchasedElsewhereByRegistryId(
        @Param("registryId") Long registryId
    );

    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = true
        order by reservation.createdAt desc
        """)
    List<WishlistGiftReservation> findActivePurchasedElsewhereByRegistryIdAndProductId(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.id = :reportId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = true
        order by reservation.createdAt desc
        """)
    Optional<WishlistGiftReservation> findActivePurchasedElsewhereByRegistryIdAndProductIdForUpdate(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId,
        @Param("reportId") Long reportId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.id = :purchaseId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.purchased = true
        """)
    Optional<WishlistGiftReservation> findActivePurchasedByRegistryIdAndProductIdForUpdate(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId,
        @Param("purchaseId") Long purchaseId
    );

    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.purchased = true
        order by reservation.createdAt desc, reservation.id desc
        """)
    List<WishlistGiftReservation> findActivePurchasedByRegistryIdAndProductId(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId
    );

    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.active = true
          and reservation.purchased = true
        order by reservation.createdAt desc, reservation.id desc
        """)
    List<WishlistGiftReservation> findActivePurchasedByRegistryId(
        @Param("registryId") Long registryId
    );

    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = true
        order by reservation.createdAt desc
        """)
    List<WishlistGiftReservation> findActivePurchasedElsewhereByUserId(
        @Param("userId") Long userId
    );

    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = true
        order by reservation.createdAt desc
        """)
    List<WishlistGiftReservation> findActivePurchasedElsewhereByUserIdAndProductId(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.id = :reportId
          and reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = true
        """)
    Optional<WishlistGiftReservation> findActivePurchasedElsewhereByUserIdAndProductIdForUpdate(
        @Param("userId") Long userId,
        @Param("productId") Long productId,
        @Param("reportId") Long reportId
    );

    @Query("""
        select coalesce(sum(reservation.quantity), 0)
        from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.active = true
          and reservation.purchased = false
          and (reservation.orderId is not null or reservation.expiresAt > CURRENT_TIMESTAMP)
        """)
    Long sumReservedQuantityByUserId(@Param("userId") Long userId);

    @Query("""
        select coalesce(sum(reservation.quantity), 0)
        from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.active = true
          and reservation.purchased = true
        """)
    Long sumPurchasedQuantityByUserId(@Param("userId") Long userId);

    @Query("""
        select coalesce(sum(reservation.quantity), 0)
        from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.active = true
          and reservation.purchased = false
          and (reservation.orderId is not null or reservation.expiresAt > CURRENT_TIMESTAMP)
        """)
    Long sumReservedQuantityByRegistryId(@Param("registryId") Long registryId);

    @Query("""
        select coalesce(sum(reservation.quantity), 0)
        from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.active = true
          and reservation.purchased = true
        """)
    Long sumPurchasedQuantityByRegistryId(@Param("registryId") Long registryId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.orderId = :orderId and reservation.active = true
        """)
    List<WishlistGiftReservation> findActiveByOrderIdForUpdate(@Param("orderId") Long orderId);

    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
        """)
    List<WishlistGiftReservation> findAllByUserIdAndProductId(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );

    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.id = :registryId
          and reservation.wishlistItem.product.id = :productId
        """)
    List<WishlistGiftReservation> findAllByRegistryIdAndProductId(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update WishlistGiftReservation reservation
        set reservation.active = false
        where reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = false
          and reservation.expiresAt <= :now
        """)
    int expireUnorderedReservations(@Param("now") Instant now);

    @Modifying(flushAutomatically = true)
    @Query("""
        update WishlistGiftReservation reservation
        set reservation.active = false
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = false
          and reservation.expiresAt <= :now
        """)
    int expireUnorderedReservationsForProduct(
        @Param("userId") Long userId,
        @Param("productId") Long productId,
        @Param("now") Instant now
    );

    @Modifying(flushAutomatically = true)
    @Query("""
        update WishlistGiftReservation reservation
        set reservation.active = false
        where reservation.shareLink.id = :registryId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
          and reservation.orderId is null
          and reservation.purchased = false
          and reservation.expiresAt <= :now
        """)
    int expireUnorderedReservationsForRegistryProduct(
        @Param("registryId") Long registryId,
        @Param("productId") Long productId,
        @Param("now") Instant now
    );
}
