package com.example.commerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;
import java.util.List;

public record CreateReturnRequestDTO(
    @NotBlank(message = "A return reason is required")
    @Size(max = 1000, message = "Return reason must be at most 1000 characters")
    String reason,
    @Valid
    @Size(min = 1, max = 100, message = "Select between 1 and 100 order items")
    List<@NotNull @Valid CreateReturnItemRequestDTO> items,
    Long exchangeProductId
) {}
