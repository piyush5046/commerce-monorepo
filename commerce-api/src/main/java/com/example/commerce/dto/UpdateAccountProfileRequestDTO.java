package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateAccountProfileRequestDTO(@NotBlank @Size(max = 100) String displayName) {}
