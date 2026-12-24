package com.example.commerce.controller;

import com.example.commerce.dto.GiftRegistrySettingsDTO;
import com.example.commerce.service.GiftRegistrySettingsService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/gift-registry/settings")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminGiftRegistrySettingsController {

    private final GiftRegistrySettingsService settingsService;

    public AdminGiftRegistrySettingsController(GiftRegistrySettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    public GiftRegistrySettingsDTO getSettings() {
        return settingsService.getSettings();
    }

    @PutMapping
    public GiftRegistrySettingsDTO updateSettings(@Valid @RequestBody GiftRegistrySettingsDTO request) {
        return settingsService.updateSettings(request);
    }
}
