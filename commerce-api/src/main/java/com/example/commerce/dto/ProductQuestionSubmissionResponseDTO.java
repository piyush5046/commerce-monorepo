package com.example.commerce.dto;

import com.example.commerce.entity.ProductQuestionStatus;
import java.time.Instant;

public record ProductQuestionSubmissionResponseDTO(
    Long id,
    Long productId,
    ProductQuestionStatus status,
    Instant createdAt
) {}
