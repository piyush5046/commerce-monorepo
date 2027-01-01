package com.example.commerce.repository;

import com.example.commerce.entity.InventoryMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, Long> {
    Page<InventoryMovement> findByProductId(Long productId, Pageable pageable);

    @Query("select max(m.id) from InventoryMovement m where m.productId = :productId")
    Long latestId(@Param("productId") Long productId);
}
