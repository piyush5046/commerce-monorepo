package com.example.commerce.repository;

import com.example.commerce.entity.NotificationOutboxEntry;
import com.example.commerce.entity.NotificationOutboxStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutboxEntry, Long> {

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
        """)
    int markSent(
        @Param("id") Long id,
        @Param("processing") NotificationOutboxStatus processing,
        @Param("sent") NotificationOutboxStatus sent,
        @Param("sentAt") Instant sentAt
    );

    Optional<NotificationOutboxEntry> findByEventKey(String eventKey);
}
