package com.example.commerce.repository;

import com.example.commerce.entity.Payment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findByIdempotencyKey(String idempotencyKey);
    Optional<Payment> findByProviderReference(String providerReference);
    Optional<Payment> findByPaymentIntentReference(String paymentIntentReference);
    Optional<Payment> findFirstByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);
    List<Payment> findByOrderIdInOrderByCreatedAtDescIdDesc(List<Long> orderIds);
}
