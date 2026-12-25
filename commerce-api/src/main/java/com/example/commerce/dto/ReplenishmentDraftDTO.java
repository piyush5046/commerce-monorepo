package com.example.commerce.dto;

import com.example.commerce.entity.ReplenishmentDraft;
import com.example.commerce.entity.ReplenishmentDraftLine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ReplenishmentDraftDTO(
    Long id, long revision, Long supplierId, String supplierName, boolean supplierActive,
    Long purchaseOrderId, Instant createdAt, Instant updatedAt, List<Line> lines
) {
    public ReplenishmentDraftDTO(ReplenishmentDraft draft, Map<Long, InventoryItemDTO> inventory) {
        this(draft.getId(), draft.getRevision(), draft.getSupplier().getId(), draft.getSupplier().getName(),
            draft.getSupplier().isActive(), draft.getPurchaseOrderId(), draft.getCreatedAt(), draft.getUpdatedAt(),
            draft.getLines().stream().map(line -> new Line(line, inventory.get(line.getProductId()))).toList());
    }

    public record Summary(Long id, long revision, Long supplierId, String supplierName, boolean supplierActive,
                          Long purchaseOrderId, Instant updatedAt) {
        public Summary(ReplenishmentDraft draft) {
            this(draft.getId(), draft.getRevision(), draft.getSupplier().getId(), draft.getSupplier().getName(),
                draft.getSupplier().isActive(), draft.getPurchaseOrderId(), draft.getUpdatedAt());
        }
    }

    public record Line(Long productId, String sku, String productName, String size, String color,
                       Integer quantity, InventoryItemDTO inventory) {
        public Line(ReplenishmentDraftLine line, InventoryItemDTO inventory) {
            this(line.getProductId(), line.getSku(), line.getProductName(), line.getVariantSize(),
                line.getVariantColor(), line.getQuantity(), inventory);
        }
    }

    public record LineInput(@NotNull @Positive Long productId, @Positive @Max(Integer.MAX_VALUE) BigDecimal quantity) {}
    public record Create(@NotNull @Positive Long supplierId,
                         @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid LineInput> lines) {}
    public record Update(@NotNull @PositiveOrZero Long expectedRevision,
                         @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid LineInput> lines) {}
    public record Convert(@NotNull @PositiveOrZero Long expectedRevision) {}
}
