package com.example.commerce.repository;

import com.example.commerce.entity.PaymentRefund;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRefundRepository extends JpaRepository<PaymentRefund, Long> {
    Optional<PaymentRefund> findByProviderReference(String providerReference);
    List<PaymentRefund> findByPaymentIdOrderByCreatedAtAscIdAsc(Long paymentId);
}
