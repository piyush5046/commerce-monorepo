package com.example.commerce.repository;

import com.example.commerce.entity.PurchaseOrderInvoice;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderInvoiceRepository extends JpaRepository<PurchaseOrderInvoice, Long> {
    Page<PurchaseOrderInvoice> findByPurchaseOrderId(Long orderId, Pageable pageable);
    Optional<PurchaseOrderInvoice> findByPurchaseOrderIdAndRequestKey(Long orderId, String requestKey);
    Optional<PurchaseOrderInvoice> findByPurchaseOrderIdAndActiveNumberKey(Long orderId, String activeNumberKey);
    Optional<PurchaseOrderInvoice> findByPurchaseOrderIdAndId(Long orderId, Long id);

    @Query(value = """
        select l.purchase_order_line_id, sum(cast(l.quantity as decimal(38, 0)))
        from purchase_order_invoice_lines l
        join purchase_order_invoices i on i.id = l.invoice_id
        where i.purchase_order_id = :orderId and i.voided_at is null
        group by l.purchase_order_line_id
        """, nativeQuery = true)
    List<Object[]> activeQuantities(@Param("orderId") Long orderId);
}
