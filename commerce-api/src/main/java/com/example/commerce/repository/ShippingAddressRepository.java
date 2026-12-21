package com.example.commerce.repository;

import com.example.commerce.entity.ShippingAddress;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShippingAddressRepository extends JpaRepository<ShippingAddress, Long> {
    List<ShippingAddress> findAllByUserIdOrderByDefaultAddressDescIdAsc(Long userId);
    Optional<ShippingAddress> findByIdAndUserId(Long id, Long userId);
    Optional<ShippingAddress> findFirstByUserIdAndIdNotOrderByIdAsc(Long userId, Long id);
    boolean existsByUserId(Long userId);
}
