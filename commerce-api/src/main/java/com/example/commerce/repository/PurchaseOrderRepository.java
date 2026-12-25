package com.example.commerce.repository;

import com.example.commerce.entity.PurchaseOrder;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PurchaseOrder p where p.id = :id")
    Optional<PurchaseOrder> findByIdForUpdate(@Param("id") Long id);

    @Query("""
        select po, (line.orderedQuantity - line.receivedQuantity)
        from PurchaseOrder po join po.lines line
        where line.productId = :productId and line.receivedQuantity < line.orderedQuantity
          and po.status in (com.example.commerce.entity.PurchaseOrderStatus.OPEN,
                            com.example.commerce.entity.PurchaseOrderStatus.PARTIALLY_RECEIVED)
        """)
    Page<Object[]> findIncoming(@Param("productId") Long productId, Pageable pageable);

    @Query(value = """
        select line.product_id, sum(cast(line.ordered_quantity as decimal(38, 0)) - line.received_quantity)
        from purchase_order_lines line
        join purchase_orders po on po.id = line.purchase_order_id
        where line.product_id in (:productIds) and po.status in ('OPEN', 'PARTIALLY_RECEIVED')
        group by line.product_id
        """, nativeQuery = true)
    List<Object[]> outstandingByProduct(@Param("productIds") Collection<Long> productIds);
}
