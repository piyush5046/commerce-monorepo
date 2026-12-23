package com.example.commerce.repository;

import com.example.commerce.entity.OrderReturn;
import com.example.commerce.entity.ReturnStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OrderReturnRepository extends JpaRepository<OrderReturn, Long> {
    @EntityGraph(attributePaths = {"items", "items.orderItem"})
    List<OrderReturn> findByOrderIdOrderByRequestedAtDesc(Long orderId);

    Optional<OrderReturn> findByIdAndOrderId(Long id, Long orderId);

    @EntityGraph(attributePaths = {"items", "items.orderItem"})
    List<OrderReturn> findByOrderIdInOrderByRequestedAtDesc(List<Long> orderIds);

    Page<OrderReturn> findByStatus(ReturnStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"order", "order.user", "items", "items.orderItem"})
    List<OrderReturn> findByIdIn(List<Long> ids);

    @Query("select r.status as status, count(r) as total from OrderReturn r group by r.status")
    List<StatusCount> countGroupedByStatus();

    interface StatusCount {
        ReturnStatus getStatus();
        long getTotal();
    }
}
