package com.example.commerce.entity;

public enum InventoryMovementReason {
    INITIAL_STOCK,
    ADMIN_ADJUSTMENT,
    ORDER_PLACED,
    ORDER_CANCELLED,
    RETURN_RECEIVED,
    RETURN_EXCHANGE,
    PURCHASE_RECEIVED,
    PURCHASE_RECEIPT_REVERSED,
    CYCLE_COUNT
}
