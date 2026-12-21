package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateReturnRequestDTO(
    @NotBlank(message = "A return reason is required")
    @Size(max = 1000, message = "Return reason must be at most 1000 characters")
    String reason
) {}
