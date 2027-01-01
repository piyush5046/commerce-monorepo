package com.example.commerce.dto;

import com.example.commerce.entity.InventoryCycleCount;
import com.example.commerce.entity.InventoryCycleCountLine;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record InventoryCycleCountDTO(
    Long id, String createdBy, Instant createdAt, String closedBy, Instant closedAt, List<Line> lines
) {
    public record Summary(Long id, String createdBy, Instant createdAt, String closedBy, Instant closedAt,
                          int lineCount, long appliedCount) {
        public Summary(InventoryCycleCount count) {
            this(count.getId(), count.getCreatedBy(), count.getCreatedAt(), count.getClosedBy(), count.getClosedAt(),
                count.getLines().size(), count.getLines().stream().filter(line -> line.getAppliedAt() != null).count());
        }
    }

    public record Line(Long id, Long productId, String sku, String productName, String size, String color,
                       long revision, String status, Integer baselineStock, Integer currentStock,
                       Integer countedStock, Long variance, boolean stale, boolean identityChanged, Instant startedAt, String startedBy,
                       Instant countedAt, String countedBy, Instant appliedAt, String appliedBy, String adjustmentReason) {
        public Line(InventoryCycleCountLine line, Integer currentStock, boolean stale, boolean identityChanged) {
            this(line.getId(), line.getProductId(), line.getSku(), line.getProductName(), line.getVariantSize(),
                line.getVariantColor(), line.getRevision(),
                line.getAppliedAt() != null ? "APPLIED" : line.getCountedStock() != null ? "COUNTED"
                    : line.getStartedAt() != null ? "COUNTING" : "NEW",
                line.getBaselineStock(), currentStock, line.getCountedStock(),
                line.getCountedStock() == null ? null : (long) line.getCountedStock() - line.getBaselineStock(),
                stale, identityChanged, line.getStartedAt(), line.getStartedBy(), line.getCountedAt(), line.getCountedBy(),
                line.getAppliedAt(), line.getAppliedBy(), line.getAdjustmentReason());
        }
    }

    public record Create(@NotBlank @Size(max = 36) String requestKey,
                         @NotNull @Size(min = 1, max = 50) List<@NotNull @Positive Long> productIds) {}
    public record Start(@NotNull @Min(0) Long expectedRevision) {}
    public record Count(@NotNull @Min(0) Long expectedRevision,
                        @NotNull @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal countedStock) {}
    public record Apply(@NotNull @Min(0) Long expectedRevision, @NotBlank @Size(max = 500) String reason) {}
    public record Close(@NotNull Boolean confirmed) {}
}
