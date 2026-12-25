package com.example.commerce.repository;

import com.example.commerce.entity.PurchaseOrderFollowUp;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderFollowUpRepository extends JpaRepository<PurchaseOrderFollowUp, Long> {
    Page<PurchaseOrderFollowUp> findByPurchaseOrderId(Long orderId, Pageable pageable);
}
