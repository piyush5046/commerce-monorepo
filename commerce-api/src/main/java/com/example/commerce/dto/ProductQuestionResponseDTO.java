package com.example.commerce.dto;

import java.time.Instant;

public record ProductQuestionResponseDTO(
    Long id,
    Long productId,
    String questionText,
    String answerText,
    Instant askedAt,
    Instant answeredAt
) {}
