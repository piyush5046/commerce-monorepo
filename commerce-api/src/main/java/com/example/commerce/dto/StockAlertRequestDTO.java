package com.example.commerce.dto;

import jakarta.validation.constraints.NotNull;

public record StockAlertRequestDTO(@NotNull Boolean notifyWhenAvailable) {}
