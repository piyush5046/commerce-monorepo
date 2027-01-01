package com.example.commerce.dto;

import com.example.commerce.entity.PurchaseOrder;
import com.example.commerce.entity.PurchaseOrderFollowUp;
import com.example.commerce.entity.PurchaseOrderLine;
import com.example.commerce.entity.PurchaseOrderReceipt;
import com.example.commerce.entity.PurchaseOrderStatus;
import com.example.commerce.util.PurchaseOrderCosts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

public record PurchaseOrderDTO(Long id, String supplier, Long supplierId, PurchaseOrderStatus status, String createdBy,
                               Instant createdAt, LocalDate expectedArrivalDate, boolean overdue,
                               LocalDate nextFollowUpDate, boolean followUpDue,
                               String cancelledBy, Instant cancelledAt, List<Line> lines,
                               String costCurrency, String estimatedTotal) {
    public PurchaseOrderDTO(PurchaseOrder order) {
        this(order, LocalDate.now(ZoneOffset.UTC));
    }

    public PurchaseOrderDTO(PurchaseOrder order, LocalDate today) {
        this(order.getId(), order.getSupplier(), order.getSupplierId(), order.getStatus(), order.getCreatedBy(), order.getCreatedAt(),
            order.getExpectedArrivalDate(), order.isOverdue(today), order.getNextFollowUpDate(), order.isFollowUpDue(today),
            order.getCancelledBy(), order.getCancelledAt(),
            order.getLines().stream().map(Line::new).toList(), order.getCostCurrency(),
            PurchaseOrderCosts.total(order.getLines().stream()
                .map(line -> new PurchaseOrderCosts.Line(line.getUnitCost(), line.getOrderedQuantity())).toList()));
    }

    public record Summary(Long id, String supplier, Long supplierId, PurchaseOrderStatus status, String createdBy, Instant createdAt,
                          LocalDate expectedArrivalDate, boolean overdue, LocalDate nextFollowUpDate, boolean followUpDue) {
        public Summary(PurchaseOrder order) {
            this(order, LocalDate.now(ZoneOffset.UTC));
        }

        public Summary(PurchaseOrder order, LocalDate today) {
            this(order.getId(), order.getSupplier(), order.getSupplierId(), order.getStatus(), order.getCreatedBy(), order.getCreatedAt(),
                order.getExpectedArrivalDate(), order.isOverdue(today), order.getNextFollowUpDate(), order.isFollowUpDue(today));
        }
    }

    public record Incoming(Long id, String supplier, PurchaseOrderStatus status, LocalDate expectedArrivalDate,
                           boolean overdue, int remainingQuantity) {
        public Incoming(PurchaseOrder order, int remainingQuantity) {
            this(order.getId(), order.getSupplier(), order.getStatus(), order.getExpectedArrivalDate(),
                order.isOverdue(LocalDate.now(ZoneOffset.UTC)), remainingQuantity);
        }
    }

    public record Line(Long id, Long productId, String sku, String productName, String size, String color,
                       int orderedQuantity, int receivedQuantity, String unitCost, String estimatedLineTotal) {
        public Line(PurchaseOrderLine line) {
            this(line.getId(), line.getProductId(), line.getSku(), line.getProductName(), line.getVariantSize(),
                line.getVariantColor(), line.getOrderedQuantity(), line.getReceivedQuantity(),
                line.getUnitCost() == null ? null : line.getUnitCost().toPlainString(),
                PurchaseOrderCosts.amount(line.getUnitCost(), line.getOrderedQuantity()));
        }
    }

    public record Receipt(Long id, Long lineId, String sku, int quantity, int expectedReceived,
                          String receivedBy, Instant receivedAt, String reversedBy, Instant reversedAt, String reversalReason) {
        public Receipt(PurchaseOrderReceipt receipt) {
            this(receipt.getId(), receipt.getLine().getId(), receipt.getLine().getSku(),
                receipt.getQuantity(), receipt.getExpectedReceived(), receipt.getReceivedBy(), receipt.getReceivedAt(),
                receipt.getReversedBy(), receipt.getReversedAt(), receipt.getReversalReason());
        }
    }

    public record FollowUp(Long id, String note, String recordedBy, Instant recordedAt) {
        public FollowUp(PurchaseOrderFollowUp followUp) {
            this(followUp.getId(), followUp.getNote(), followUp.getRecordedBy(), followUp.getRecordedAt());
        }

    }

    public record CostSuggestion(Long orderId, Instant createdAt, String currency, String unitCost,
                                 PurchaseOrderStatus status) {}
    public record CostSuggestionResponse(CostSuggestion suggestion) {}

    public record CreateRequest(@Size(max = 200) String supplier,
                                @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid CreateLine> lines,
                                LocalDate expectedArrivalDate, @Positive Long supplierId, String costCurrency) {
        public CreateRequest(String supplier, List<CreateLine> lines, LocalDate expectedArrivalDate) {
            this(supplier, lines, expectedArrivalDate, null, null);
        }
        public CreateRequest(String supplier, List<CreateLine> lines, LocalDate expectedArrivalDate, Long supplierId) {
            this(supplier, lines, expectedArrivalDate, supplierId, null);
        }
    }
    public record ArrivalUpdate(@NotNull Boolean enabled, LocalDate expectedDate, LocalDate expectedArrivalDate) {}
    public record FollowUpReminderUpdate(@NotNull Boolean enabled, LocalDate expectedDate, LocalDate nextFollowUpDate) {}
    public record FollowUpRequest(@NotBlank @Size(max = 2000) String note) {}
    public record CreateLine(@NotNull @Positive Long productId,
                             @NotNull @Positive @Max(Integer.MAX_VALUE) BigDecimal quantity,
                             @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal unitCost) {
        public CreateLine(Long productId, BigDecimal quantity) { this(productId, quantity, null); }
    }
    public record ReceiveRequest(@NotNull @Positive Long lineId, @NotBlank @Size(max = 36) String requestKey,
                                 @NotNull @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal expectedReceived,
                                 @NotNull @Positive @Max(Integer.MAX_VALUE) BigDecimal quantity) {}
    public record ReverseReceiptRequest(@NotBlank @Size(max = 500) String reason) {}
}
