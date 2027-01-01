package com.example.commerce.repository;

import com.example.commerce.entity.PurchaseOrder;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.time.Instant;
import java.math.BigDecimal;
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

    String OVERDUE_FILTER = """
        po.expectedArrivalDate < :today
          and po.status in (com.example.commerce.entity.PurchaseOrderStatus.OPEN,
                            com.example.commerce.entity.PurchaseOrderStatus.PARTIALLY_RECEIVED)
        """;

    @Query("select po.id from PurchaseOrder po where " + OVERDUE_FILTER + " and po.id > :afterId order by po.id")
    List<Long> findOverdueIdsAfter(@Param("afterId") long afterId, @Param("today") LocalDate today, Pageable pageable);

    @Query("select po from PurchaseOrder po where " + OVERDUE_FILTER)
    Page<PurchaseOrder> findOverdue(@Param("today") LocalDate today, Pageable pageable);

    String FOLLOW_UP_DUE_FILTER = """
        po.nextFollowUpDate <= :today
          and po.status in (com.example.commerce.entity.PurchaseOrderStatus.OPEN,
                            com.example.commerce.entity.PurchaseOrderStatus.PARTIALLY_RECEIVED)
        """;

    @Query("select po from PurchaseOrder po where " + FOLLOW_UP_DUE_FILTER)
    Page<PurchaseOrder> findFollowUpDue(@Param("today") LocalDate today, Pageable pageable);

    @Query("select po.id from PurchaseOrder po where " + FOLLOW_UP_DUE_FILTER + " and po.id > :afterId order by po.id")
    List<Long> findFollowUpDueIdsAfter(@Param("afterId") long afterId, @Param("today") LocalDate today, Pageable pageable);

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

    interface CostSuggestion {
        Long getOrderId();
        Instant getCreatedAt();
        String getCurrency();
        BigDecimal getUnitCost();
        com.example.commerce.entity.PurchaseOrderStatus getStatus();
    }

    String COST_HISTORY_QUERY = """
        select po.id as orderId, po.createdAt as createdAt, po.costCurrency as currency,
               line.unitCost as unitCost, po.status as status
        from PurchaseOrder po join po.lines line
        where po.supplierId = :supplierId and line.productId = :productId
          and line.unitCost is not null and po.costCurrency is not null
        order by po.createdAt desc, po.id desc, line.id desc
        """;

    @Query(COST_HISTORY_QUERY)
    List<CostSuggestion> findLatestCost(@Param("supplierId") Long supplierId,
                                        @Param("productId") Long productId, Pageable pageable);

    @Query(value = COST_HISTORY_QUERY, countQuery = """
        select count(line.id) from PurchaseOrder po join po.lines line
        where po.supplierId = :supplierId and line.productId = :productId
          and line.unitCost is not null and po.costCurrency is not null
        """)
    Page<CostSuggestion> findCostHistory(@Param("supplierId") Long supplierId,
                                         @Param("productId") Long productId, Pageable pageable);
}
