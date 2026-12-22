package com.example.commerce.repository;

import com.example.commerce.entity.Payment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findByIdempotencyKey(String idempotencyKey);
    Optional<Payment> findByProviderReference(String providerReference);
    Optional<Payment> findByPaymentIntentReference(String paymentIntentReference);
    Optional<Payment> findFirstByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);
    @Query("""
        select p from Payment p where p.order.id in :orderIds
          and not exists (
            select newer.id from Payment newer where newer.order = p.order
              and (newer.createdAt > p.createdAt
                or (newer.createdAt = p.createdAt and newer.id > p.id))
          )
        """)
    List<Payment> findLatestByOrderIds(@Param("orderIds") List<Long> orderIds);
}
