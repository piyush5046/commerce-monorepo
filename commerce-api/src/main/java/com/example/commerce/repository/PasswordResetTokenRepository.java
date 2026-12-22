package com.example.commerce.repository;

import com.example.commerce.entity.PasswordResetToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PasswordResetToken> findByTokenHashAndUsedAtIsNullAndExpiresAtAfter(String tokenHash, Instant now);

    @Modifying
    @Query("update PasswordResetToken token set token.usedAt = :now where token.user.id = :userId and token.usedAt is null")
    int invalidateActiveForUser(@Param("userId") Long userId, @Param("now") Instant now);

    boolean existsByUser_IdAndCreatedAtAfter(Long userId, Instant createdAt);
}
