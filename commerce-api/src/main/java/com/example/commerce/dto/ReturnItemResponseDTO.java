package com.example.commerce.dto;

public record ReturnItemResponseDTO(
    Long orderItemId,
    String productName,
    String sku,
    int quantity
) {}
