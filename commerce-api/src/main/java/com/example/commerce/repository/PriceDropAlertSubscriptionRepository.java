package com.example.commerce.repository;

import com.example.commerce.entity.PriceDropAlertSubscription;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PriceDropAlertSubscriptionRepository extends JpaRepository<PriceDropAlertSubscription, Long> {

    Optional<PriceDropAlertSubscription> findByUserIdAndProductId(Long userId, Long productId);

    @Query("""
        select subscription.product.id from PriceDropAlertSubscription subscription
        where subscription.user.id = :userId and subscription.active = true
        """)
    List<Long> findActiveProductIdsByUserId(@Param("userId") Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select subscription from PriceDropAlertSubscription subscription
        where subscription.product.id = :productId and subscription.active = true
        """)
    List<PriceDropAlertSubscription> findActiveByProductIdForUpdate(@Param("productId") Long productId);
}
