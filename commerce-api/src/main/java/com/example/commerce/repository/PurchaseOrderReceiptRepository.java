package com.example.commerce.repository;

import com.example.commerce.entity.PurchaseOrderReceipt;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderReceiptRepository extends JpaRepository<PurchaseOrderReceipt, Long> {
    Optional<PurchaseOrderReceipt> findByPurchaseOrderIdAndRequestKey(Long orderId, String requestKey);
    Page<PurchaseOrderReceipt> findByPurchaseOrderId(Long orderId, Pageable pageable);
}
