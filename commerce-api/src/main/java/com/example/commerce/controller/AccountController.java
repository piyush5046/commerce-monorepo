package com.example.commerce.controller;

import com.example.commerce.dto.AccountProfileResponseDTO;
import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.ChangePasswordRequestDTO;
import com.example.commerce.dto.UpdateAccountProfileRequestDTO;
import com.example.commerce.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account")
@CrossOrigin(origins = "http://localhost:4200")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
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

    @PutMapping("/password")
    public AuthResponseDTO changePassword(
        @Valid @RequestBody ChangePasswordRequestDTO request,
        Authentication authentication
    ) {
        return accountService.changePassword(authentication.getName(), request);
    }
}
