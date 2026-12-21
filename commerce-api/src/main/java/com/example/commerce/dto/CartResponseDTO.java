package com.example.commerce.dto;

import java.math.BigDecimal;
import java.util.List;

public record CartResponseDTO(
    List<CartItemResponseDTO> items,
    int totalItems,
    BigDecimal subtotal
) {}