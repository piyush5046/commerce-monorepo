package com.example.commerce.controller;

import com.example.commerce.dto.AccountProfileResponseDTO;
import com.example.commerce.dto.AbandonedCartPreferencesRequestDTO;
import com.example.commerce.dto.AbandonedCartPreferencesResponseDTO;
import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.ChangePasswordRequestDTO;
import com.example.commerce.dto.GuestOrderClaimRequestDTO;
import com.example.commerce.dto.ShipmentNotificationPreferencesRequestDTO;
import com.example.commerce.dto.ShipmentNotificationPreferencesResponseDTO;
import com.example.commerce.dto.UpdateAccountProfileRequestDTO;
import com.example.commerce.service.AccountService;
import com.example.commerce.service.GuestOrderClaimService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account")
@CrossOrigin(origins = "http://localhost:4200")
public class AccountController {

    private final AccountService accountService;
    private final GuestOrderClaimService guestOrderClaimService;

    public AccountController(AccountService accountService, GuestOrderClaimService guestOrderClaimService) {
        this.accountService = accountService;
        this.guestOrderClaimService = guestOrderClaimService;
    }

    @GetMapping
    public AccountProfileResponseDTO getProfile(Authentication authentication) {
        return accountService.getProfile(authentication.getName());
    }

    @PutMapping
    public AccountProfileResponseDTO updateProfile(
        @Valid @RequestBody UpdateAccountProfileRequestDTO request,
        Authentication authentication
    ) {
        return accountService.updateProfile(authentication.getName(), request);
    }

    @GetMapping("/notification-preferences/shipment")
    public ShipmentNotificationPreferencesResponseDTO getShipmentNotificationPreferences(
        Authentication authentication
    ) {
        return accountService.getShipmentNotificationPreferences(authentication.getName());
    }

    @PutMapping("/notification-preferences/shipment")
    public ShipmentNotificationPreferencesResponseDTO updateShipmentNotificationPreferences(
        @Valid @RequestBody ShipmentNotificationPreferencesRequestDTO request,
        Authentication authentication
    ) {
        return accountService.updateShipmentNotificationPreferences(authentication.getName(), request);
    }

    @GetMapping("/notification-preferences/abandoned-cart")
    public AbandonedCartPreferencesResponseDTO getAbandonedCartPreferences(Authentication authentication) {
        return accountService.getAbandonedCartPreferences(authentication.getName());
    }

    @PutMapping("/notification-preferences/abandoned-cart")
    public AbandonedCartPreferencesResponseDTO updateAbandonedCartPreferences(
        @Valid @RequestBody AbandonedCartPreferencesRequestDTO request,
        Authentication authentication
    ) {
        return accountService.updateAbandonedCartPreferences(authentication.getName(), request.enabled());
    }

    @PutMapping("/password")
    public AuthResponseDTO changePassword(
        @Valid @RequestBody ChangePasswordRequestDTO request,
        Authentication authentication
    ) {
        return accountService.changePassword(authentication.getName(), request);
    }

    @PostMapping("/guest-orders/claim")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestGuestOrderClaim(
        @Valid @RequestBody GuestOrderClaimRequestDTO request,
        Authentication authentication
    ) {
        guestOrderClaimService.requestClaim(authentication.getName(), request.guestAccessToken());
    }
}
