package com.example.commerce.repository;

import com.example.commerce.entity.ReplenishmentDraft;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReplenishmentDraftRepository extends JpaRepository<ReplenishmentDraft, Long> {
    @EntityGraph(attributePaths = "supplier")
    Page<ReplenishmentDraft> findByOwnerId(Long ownerId, Pageable pageable);

    @EntityGraph(attributePaths = "supplier")
    Optional<ReplenishmentDraft> findByIdAndOwnerId(Long id, Long ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from ReplenishmentDraft d where d.id = :id and d.ownerId = :ownerId")
    Optional<ReplenishmentDraft> findOwnedForUpdate(@Param("id") Long id, @Param("ownerId") Long ownerId);
}
