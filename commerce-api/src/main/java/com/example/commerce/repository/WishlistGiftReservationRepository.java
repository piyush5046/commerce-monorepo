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
    List<WishlistGiftReservation> findActiveByUserIdAndProductIdForUpdate(
        @Param("userId") Long userId,
        @Param("productId") Long productId
    );

    @Query("""
        select reservation.wishlistItem.id, sum(reservation.quantity)
        from WishlistGiftReservation reservation
        where reservation.shareLink.id = :shareLinkId and reservation.active = true
        group by reservation.wishlistItem.id
        """)
    List<Object[]> findActiveQuantitiesByShareLinkId(@Param("shareLinkId") Long shareLinkId);

    @Query("""
        select reservation.wishlistItem.product.id, sum(reservation.quantity)
        from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId and reservation.active = true
        group by reservation.wishlistItem.product.id
        """)
    List<Object[]> findActiveQuantitiesByUserId(@Param("userId") Long userId);

    @Query("""
        select coalesce(sum(reservation.quantity), 0)
        from WishlistGiftReservation reservation
        where reservation.shareLink.user.id = :userId
          and reservation.wishlistItem.product.id = :productId
          and reservation.active = true
        """)
    Long sumActiveQuantityByUserIdAndProductId(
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
