package com.example.commerce.dto;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record CreateOrderRequestDTO(
    @NotEmpty List<OrderItemRequestDTO> items
) {}