package com.example.commerce.repository;

import com.example.commerce.entity.OrderReturn;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderReturnRepository extends JpaRepository<OrderReturn, Long> {
    @EntityGraph(attributePaths = {"items", "items.orderItem"})
    List<OrderReturn> findByOrderIdOrderByRequestedAtDesc(Long orderId);

    Optional<OrderReturn> findByIdAndOrderId(Long id, Long orderId);

    @EntityGraph(attributePaths = {"items", "items.orderItem"})
    List<OrderReturn> findByOrderIdInOrderByRequestedAtDesc(List<Long> orderIds);
}
