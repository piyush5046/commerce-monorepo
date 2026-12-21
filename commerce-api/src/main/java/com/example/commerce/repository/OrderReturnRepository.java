package com.example.commerce.repository;

import com.example.commerce.entity.OrderReturn;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderReturnRepository extends JpaRepository<OrderReturn, Long> {
    Optional<OrderReturn> findByOrderId(Long orderId);
    List<OrderReturn> findByOrderIdInOrderByRequestedAtDesc(List<Long> orderIds);
}
