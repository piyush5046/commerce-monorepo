package com.example.commerce.repository;

import com.example.commerce.entity.OrderActivity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderActivityRepository extends JpaRepository<OrderActivity, Long> {
    Page<OrderActivity> findByOrderIdOrderByIdAsc(Long orderId, Pageable pageable);
}
