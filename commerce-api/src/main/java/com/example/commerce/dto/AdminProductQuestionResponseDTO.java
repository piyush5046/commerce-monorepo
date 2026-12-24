package com.example.commerce.dto;

import com.example.commerce.entity.ProductQuestionStatus;
import java.time.Instant;

public record AdminProductQuestionResponseDTO(
    Long id,
    Long productId,
    String productName,
    String questionText,
    String answerText,
    ProductQuestionStatus status,
    Instant createdAt,
    Instant answeredAt,
    Instant moderatedAt
) {}
