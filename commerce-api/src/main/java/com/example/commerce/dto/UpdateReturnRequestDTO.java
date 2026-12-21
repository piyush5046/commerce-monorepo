package com.example.commerce.dto;

import com.example.commerce.entity.ReturnDecision;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateReturnRequestDTO(
    @NotNull(message = "Return status is required")
    ReturnDecision decision,
    @Size(max = 1000, message = "Admin note must be at most 1000 characters")
    String adminNote
) {}
