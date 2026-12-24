package com.example.commerce.repository;

import com.example.commerce.entity.WishlistShareLink;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistShareLinkRepository extends JpaRepository<WishlistShareLink, Long> {

    Optional<WishlistShareLink> findByUserId(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select link from WishlistShareLink link
        where link.active = true
          and link.eventReminderEnabled = true
          and link.eventDate between :fromDate and :throughDate
          and link.eventReminderQueuedAt is null
        order by link.eventDate, link.id
        """)
    List<WishlistShareLink> findDueEventRemindersForUpdate(
        @Param("fromDate") LocalDate fromDate,
        @Param("throughDate") LocalDate throughDate
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select link from WishlistShareLink link where link.user.id = :userId")
    Optional<WishlistShareLink> findByUserIdForUpdate(@Param("userId") Long userId);

    Optional<WishlistShareLink> findByTokenHashAndActiveTrue(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select link from WishlistShareLink link
        where link.tokenHash = :tokenHash and link.active = true
        """)
    Optional<WishlistShareLink> findActiveByTokenHashForUpdate(@Param("tokenHash") String tokenHash);
}
