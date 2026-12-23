package com.example.commerce.repository;

import com.example.commerce.entity.GuestOrderClaimToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GuestOrderClaimTokenRepository extends JpaRepository<GuestOrderClaimToken, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<GuestOrderClaimToken> findByTokenHashAndUsedAtIsNullAndExpiresAtAfter(String tokenHash, Instant now);

    @Modifying
    @Query("update GuestOrderClaimToken token set token.usedAt = :now "
        + "where token.order.id = :orderId and token.usedAt is null")
    int invalidateActiveForOrder(@Param("orderId") Long orderId, @Param("now") Instant now);

    boolean existsByOrder_IdAndCreatedAtAfter(Long orderId, Instant createdAt);
}
