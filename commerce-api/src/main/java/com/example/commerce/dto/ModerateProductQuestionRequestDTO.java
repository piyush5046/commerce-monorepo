package com.example.commerce.dto;

import com.example.commerce.entity.ProductQuestionDecision;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ModerateProductQuestionRequestDTO(
    @NotNull ProductQuestionDecision decision,
    @Size(max = 2000) String answerText
) {}
