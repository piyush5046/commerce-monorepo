package com.example.commerce.repository;

import com.example.commerce.entity.ShipmentTrackingEvent;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentTrackingEventRepository extends JpaRepository<ShipmentTrackingEvent, Long> {
    Optional<ShipmentTrackingEvent> findByOrder_IdAndEventKey(Long orderId, String eventKey);
    Page<ShipmentTrackingEvent> findByOrder_IdOrderByOccurredAtAscIdAsc(Long orderId, Pageable pageable);
}
