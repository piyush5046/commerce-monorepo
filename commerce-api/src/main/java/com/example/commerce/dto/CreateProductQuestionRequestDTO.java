package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateProductQuestionRequestDTO(
    @NotBlank @Size(max = 1000) String questionText
) {}
