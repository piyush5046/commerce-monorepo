package com.example.commerce.repository;

import com.example.commerce.entity.GiftRegistrySettings;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GiftRegistrySettingsRepository extends JpaRepository<GiftRegistrySettings, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select settings from GiftRegistrySettings settings where settings.id = :id")
    Optional<GiftRegistrySettings> findByIdForUpdate(@Param("id") Long id);
}
