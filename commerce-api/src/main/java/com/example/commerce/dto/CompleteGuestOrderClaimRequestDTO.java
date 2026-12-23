package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record CompleteGuestOrderClaimRequestDTO(
    @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{40,64}") String token
) {}
