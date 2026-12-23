package com.example.commerce.dto;

import java.util.List;

public record AdminShipmentExceptionPageDTO(
    List<AdminShipmentExceptionDTO> items,
    int page,
    int size,
    long totalElements,
    int totalPages
) {}
