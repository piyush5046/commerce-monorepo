package com.example.commerce.repository;

import com.example.commerce.entity.InventoryCycleCount;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryCycleCountRepository extends JpaRepository<InventoryCycleCount, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from InventoryCycleCount c where c.id = :id")
    Optional<InventoryCycleCount> findForUpdate(@Param("id") Long id);
    Optional<InventoryCycleCount> findByCreatedByAndRequestKey(String createdBy, String requestKey);
}
