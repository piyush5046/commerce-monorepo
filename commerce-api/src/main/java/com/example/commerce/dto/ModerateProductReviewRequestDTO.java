package com.example.commerce.dto;

import com.example.commerce.entity.ReviewModerationDecision;
import jakarta.validation.constraints.NotNull;

public record ModerateProductReviewRequestDTO(
    @NotNull ReviewModerationDecision decision
) {}
