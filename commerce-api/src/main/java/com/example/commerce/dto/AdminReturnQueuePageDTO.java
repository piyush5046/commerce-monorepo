package com.example.commerce.dto;

import com.example.commerce.entity.ReturnStatus;
import java.util.List;
import java.util.Map;

public record AdminReturnQueuePageDTO(
    List<AdminReturnQueueItemDTO> items,
    Map<ReturnStatus, Long> counts,
    long overdueCount,
    int page,
    int size,
    long totalElements,
    int totalPages
) {}
