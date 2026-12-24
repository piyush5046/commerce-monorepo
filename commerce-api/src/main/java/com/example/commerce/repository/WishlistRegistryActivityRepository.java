package com.example.commerce.repository;

import com.example.commerce.entity.WishlistRegistryActivity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WishlistRegistryActivityRepository
    extends JpaRepository<WishlistRegistryActivity, Long> {

    List<WishlistRegistryActivity> findTop50ByRegistryIdOrderByOccurredAtDescIdDesc(Long registryId);
}
