package com.example.commerce.repository;

import com.example.commerce.entity.NotificationOutboxEntry;
import com.example.commerce.entity.NotificationOutboxStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutboxEntry, Long>,
    JpaSpecificationExecutor<NotificationOutboxEntry> {

    boolean existsByEventKey(String eventKey);

    @Query("""
        select entry.id from NotificationOutboxEntry entry
        where (entry.status = :pending and entry.nextAttemptAt <= :now)
           or (entry.status = :processing and entry.leaseExpiresAt <= :now)
        order by entry.createdAt, entry.id
        """)
    List<Long> findDueIds(
        @Param("pending") NotificationOutboxStatus pending,
        @Param("processing") NotificationOutboxStatus processing,
        @Param("now") Instant now,
        Pageable pageable
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :failed, entry.leaseExpiresAt = null, entry.lastError = :lastError
        where entry.status = :processing
          and entry.leaseExpiresAt <= :now
          and entry.attempts >= :maxAttempts
        """)
    int failExpiredClaims(
        @Param("processing") NotificationOutboxStatus processing,
        @Param("failed") NotificationOutboxStatus failed,
        @Param("now") Instant now,
        @Param("maxAttempts") int maxAttempts,
        @Param("lastError") String lastError
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :processing,
            entry.leaseExpiresAt = :leaseExpiresAt,
            entry.attempts = entry.attempts + 1
        where entry.id = :id
          and entry.attempts < :maxAttempts
          and ((entry.status = :pending and entry.nextAttemptAt <= :now)
            or (entry.status = :processing and entry.leaseExpiresAt <= :now))
        """)
    int claimIfAvailable(
        @Param("id") Long id,
        @Param("pending") NotificationOutboxStatus pending,
        @Param("processing") NotificationOutboxStatus processing,
        @Param("now") Instant now,
        @Param("leaseExpiresAt") Instant leaseExpiresAt,
        @Param("maxAttempts") int maxAttempts
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :sent,
            entry.sentAt = :sentAt,
            entry.leaseExpiresAt = null,
            entry.lastError = null
        where entry.id = :id and entry.status = :processing
          and entry.leaseExpiresAt = :leaseExpiresAt and entry.retryGeneration = :generation
        """)
    int markSent(
        @Param("id") Long id,
        @Param("processing") NotificationOutboxStatus processing,
        @Param("sent") NotificationOutboxStatus sent,
        @Param("sentAt") Instant sentAt,
        @Param("leaseExpiresAt") Instant leaseExpiresAt,
        @Param("generation") int generation
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :status, entry.lastError = :lastError,
            entry.leaseExpiresAt = null, entry.nextAttemptAt = :nextAttemptAt
        where entry.id = :id and entry.status = :processing
          and entry.leaseExpiresAt = :leaseExpiresAt and entry.retryGeneration = :generation
        """)
    int recordFailure(
        @Param("id") Long id, @Param("processing") NotificationOutboxStatus processing,
        @Param("status") NotificationOutboxStatus status, @Param("lastError") String lastError,
        @Param("nextAttemptAt") Instant nextAttemptAt, @Param("leaseExpiresAt") Instant leaseExpiresAt,
        @Param("generation") int generation
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :pending, entry.attempts = 0, entry.nextAttemptAt = :now,
            entry.leaseExpiresAt = null, entry.retryGeneration = entry.retryGeneration + 1
        where entry.id = :id and entry.status = :failed and entry.retryGeneration = :generation
          and entry.retryGeneration < 2147483647
        """)
    int retryFailed(
        @Param("id") Long id, @Param("failed") NotificationOutboxStatus failed,
        @Param("pending") NotificationOutboxStatus pending, @Param("generation") int generation,
        @Param("now") Instant now
    );

    Optional<NotificationOutboxEntry> findByEventKey(String eventKey);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :cancelled, entry.lastError = 'Cart no longer abandoned',
            entry.leaseExpiresAt = null
        where entry.status = :pending and entry.eventKey like concat(:eventPrefix, '%')
        """)
    int cancelPendingCartReminders(
        @Param("eventPrefix") String eventPrefix,
        @Param("pending") NotificationOutboxStatus pending,
        @Param("cancelled") NotificationOutboxStatus cancelled
    );

    @Modifying
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :cancelled, entry.lastError = 'Cart no longer abandoned',
            entry.leaseExpiresAt = null
        where entry.id = :id and entry.status = :processing
          and entry.leaseExpiresAt = :leaseExpiresAt and entry.retryGeneration = :generation
        """)
    int cancelClaimedCartReminder(
        @Param("id") Long id,
        @Param("processing") NotificationOutboxStatus processing,
        @Param("cancelled") NotificationOutboxStatus cancelled,
        @Param("leaseExpiresAt") Instant leaseExpiresAt,
        @Param("generation") int generation
    );

    @Modifying
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :cancelled, entry.lastError = 'Gift registry reminder is no longer current',
            entry.leaseExpiresAt = null
        where entry.id = :id and entry.status = :processing
          and entry.leaseExpiresAt = :leaseExpiresAt and entry.retryGeneration = :generation
        """)
    int cancelClaimedEventReminder(
        @Param("id") Long id,
        @Param("processing") NotificationOutboxStatus processing,
        @Param("cancelled") NotificationOutboxStatus cancelled,
        @Param("leaseExpiresAt") Instant leaseExpiresAt,
        @Param("generation") int generation
    );

    @Modifying(flushAutomatically = true)
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :cancelled, entry.lastError = 'Purchase order alert is no longer current',
            entry.leaseExpiresAt = null
        where entry.status in (:pending, :failed) and entry.eventKey like concat(:eventPrefix, '%')
        """)
    int cancelPendingPurchaseOrderAlerts(
        @Param("eventPrefix") String eventPrefix,
        @Param("pending") NotificationOutboxStatus pending,
        @Param("failed") NotificationOutboxStatus failed,
        @Param("cancelled") NotificationOutboxStatus cancelled
    );

    @Modifying
    @Query("""
        update NotificationOutboxEntry entry
        set entry.status = :cancelled, entry.lastError = 'Purchase order alert is no longer current',
            entry.leaseExpiresAt = null
        where entry.id = :id and entry.status = :processing
          and entry.leaseExpiresAt = :leaseExpiresAt and entry.retryGeneration = :generation
        """)
    int cancelClaimedPurchaseOrderAlert(
        @Param("id") Long id,
        @Param("processing") NotificationOutboxStatus processing,
        @Param("cancelled") NotificationOutboxStatus cancelled,
        @Param("leaseExpiresAt") Instant leaseExpiresAt,
        @Param("generation") int generation
    );
}
