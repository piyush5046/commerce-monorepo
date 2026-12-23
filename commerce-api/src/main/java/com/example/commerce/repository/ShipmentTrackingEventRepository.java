package com.example.commerce.repository;

import com.example.commerce.dto.ShipmentTrackingStatus;
import com.example.commerce.entity.ShipmentTrackingEvent;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;

public interface ShipmentTrackingEventRepository extends JpaRepository<ShipmentTrackingEvent, Long> {
    Optional<ShipmentTrackingEvent> findByOrder_IdAndEventKey(Long orderId, String eventKey);
    Page<ShipmentTrackingEvent> findByOrder_IdOrderByOccurredAtAscIdAsc(Long orderId, Pageable pageable);

    @EntityGraph(attributePaths = "order")
    Page<ShipmentTrackingEvent> findByStatusAndResolvedAtIsNullOrderByOccurredAtAscIdAsc(
        ShipmentTrackingStatus status,
        Pageable pageable
    );

    @EntityGraph(attributePaths = "order")
    Page<ShipmentTrackingEvent> findByStatusAndResolvedAtIsNotNullOrderByResolvedAtDescIdDesc(
        ShipmentTrackingStatus status,
        Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select event from ShipmentTrackingEvent event where event.id = :id")
    Optional<ShipmentTrackingEvent> findByIdForUpdate(@Param("id") Long id);
}
