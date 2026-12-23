package com.example.commerce.repository;

import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.ReturnStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderReturnRepository extends JpaRepository<OrderReturn, Long> {
    @EntityGraph(attributePaths = {"items", "items.orderItem"})
    List<OrderReturn> findByOrderIdOrderByRequestedAtDesc(Long orderId);

    Optional<OrderReturn> findByIdAndOrderId(Long id, Long orderId);

    @EntityGraph(attributePaths = {"items", "items.orderItem"})
    List<OrderReturn> findByOrderIdInOrderByRequestedAtDesc(List<Long> orderIds);

    Page<OrderReturn> findByStatus(ReturnStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"order", "order.user"})
    Page<OrderReturn> findByStatusIn(List<ReturnStatus> statuses, Pageable pageable);

    @EntityGraph(attributePaths = {"order", "order.user", "items", "items.orderItem"})
    List<OrderReturn> findByIdIn(List<Long> ids);

    @Query("select r.status as status, count(r) as total from OrderReturn r group by r.status")
    List<StatusCount> countGroupedByStatus();

    @Query("""
        select count(r) from OrderReturn r
        where (r.status = :requestedStatus and r.requestedAt <= :requestedCutoff)
            or (r.status = :inTransitStatus and r.inTransitAt is not null
                and r.inTransitAt <= :inTransitCutoff)
            or (r.status = :receivedStatus and r.receivedAt is not null
                and r.receivedAt <= :receivedCutoff)
        """)
    long countOverdue(
        @Param("requestedStatus") ReturnStatus requestedStatus,
        @Param("requestedCutoff") Instant requestedCutoff,
        @Param("inTransitStatus") ReturnStatus inTransitStatus,
        @Param("inTransitCutoff") Instant inTransitCutoff,
        @Param("receivedStatus") ReturnStatus receivedStatus,
        @Param("receivedCutoff") Instant receivedCutoff
    );

    interface StatusCount {
        ReturnStatus getStatus();
        long getTotal();
    }
}
