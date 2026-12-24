package com.example.commerce.repository;

import com.example.commerce.entity.WishlistGiftReservation;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistGiftReservationRepository extends JpaRepository<WishlistGiftReservation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.id = :shareLinkId
          and reservation.wishlistItem.id = :wishlistItemId
        """)
    Optional<WishlistGiftReservation> findByShareLinkIdAndWishlistItemIdForUpdate(
        @Param("shareLinkId") Long shareLinkId,
        @Param("wishlistItemId") Long wishlistItemId
    );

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
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
        """)
    Optional<WishlistGiftReservation> findActiveByUserIdAndProductIdForUpdate(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );

    @Query("""
        select reservation.wishlistItem.id from WishlistGiftReservation reservation
        where reservation.shareLink.id = :shareLinkId and reservation.active = true
        """)
    List<Long> findActiveWishlistItemIdsByShareLinkId(@Param("shareLinkId") Long shareLinkId);

    @Query("""
        select reservation.wishlistItem.product.id from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId and reservation.active = true
        """)
    List<Long> findActiveProductIdsByUserId(@Param("userId") Long userId);

    @Query("""
        select case when count(reservation) > 0 then true else false end
        from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
        """)
    boolean existsActiveByUserIdAndProductId(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );

    @Query("""
        select reservation from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
        """)
    List<WishlistGiftReservation> findAllByUserIdAndProductId(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );
}
