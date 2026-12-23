package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record GuestOrderClaimRequestDTO(
    @NotBlank @Pattern(regexp = "[0-9a-fA-F-]{36}") String guestAccessToken
) {}
