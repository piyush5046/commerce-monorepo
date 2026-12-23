package com.example.commerce.repository;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.PaymentStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {
    Optional<Order> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);
    Optional<Order> findByGuestAccessTokenHash(String guestAccessTokenHash);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.guestAccessTokenHash = :tokenHash")
    Optional<Order> findGuestOrderForClaim(@Param("tokenHash") String tokenHash);
    Optional<Order> findByGuestIdempotencyKey(String guestIdempotencyKey);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where upper(o.orderNumber) = upper(:orderNumber)")
    Optional<Order> findOrderForShipment(@Param("orderNumber") String orderNumber);
    List<Order> findAllByUserIdOrderByCreatedAtDesc(Long userId);
    List<Order> findAllByOrderByCreatedAtDesc();

    @Query("""
        select o.id from Order o
        where o.id > :afterId
          and o.status in :activeStatuses
          and o.createdAt <= :cutoff
          and not exists (
              select p.id from Payment p
              where p.order = o and p.status not in :unpaidStatuses
          )
        order by o.id
        """)
    List<Long> findUnpaidOrderIdsBefore(
        @Param("afterId") Long afterId,
        @Param("activeStatuses") List<OrderStatus> activeStatuses,
        @Param("cutoff") Instant cutoff,
        @Param("unpaidStatuses") List<PaymentStatus> unpaidStatuses,
        Pageable pageable
    );
}