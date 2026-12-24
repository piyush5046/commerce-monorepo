package com.example.commerce.service;

import com.example.commerce.dto.GiftRegistrySettingsDTO;
import com.example.commerce.entity.GiftRegistrySettings;
import com.example.commerce.repository.GiftRegistrySettingsRepository;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GiftRegistrySettingsService {

    private final GiftRegistrySettingsRepository repository;

    public GiftRegistrySettingsService(GiftRegistrySettingsRepository repository) {
        this.repository = repository;
    }

    public GiftRegistrySettingsDTO getSettings() {
        GiftRegistrySettings settings = repository.findById(GiftRegistrySettings.SINGLETON_ID)
            .orElseThrow(() -> new IllegalStateException("Gift registry settings are missing."));
        return toResponse(settings);
    }

    public Duration reservationHoldDuration() {
        return Duration.ofHours(getSettings().reservationHoldHours());
    }

    @Transactional
    public GiftRegistrySettingsDTO updateSettings(GiftRegistrySettingsDTO request) {
        GiftRegistrySettings settings = repository.findByIdForUpdate(GiftRegistrySettings.SINGLETON_ID)
            .orElseThrow(() -> new IllegalStateException("Gift registry settings are missing."));
        settings.setReservationHoldHours(request.reservationHoldHours());
        return toResponse(repository.save(settings));
    }

    private GiftRegistrySettingsDTO toResponse(GiftRegistrySettings settings) {
        return new GiftRegistrySettingsDTO(settings.getReservationHoldHours());
    }
}
