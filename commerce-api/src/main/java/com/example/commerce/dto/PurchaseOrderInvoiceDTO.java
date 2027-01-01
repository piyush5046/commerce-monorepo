package com.example.commerce.dto;

import com.example.commerce.entity.PurchaseOrderInvoice;
import com.example.commerce.entity.PurchaseOrderInvoiceLine;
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
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record PurchaseOrderInvoiceDTO(
    Long id, Long orderId, String invoiceNumber, LocalDate invoiceDate, String currency,
    String subtotal, String recordedBy, Instant recordedAt, String voidedBy, Instant voidedAt,
    String voidReason, List<Line> lines
) {
    public PurchaseOrderInvoiceDTO(PurchaseOrderInvoice invoice) {
        this(invoice.getId(), invoice.getPurchaseOrder().getId(), invoice.getInvoiceNumber(),
            invoice.getInvoiceDate(), invoice.getCurrency(),
            PurchaseOrderCosts.total(invoice.getLines().stream()
                .map(line -> new PurchaseOrderCosts.Line(line.getUnitCost(), line.getQuantity())).toList()),
            invoice.getRecordedBy(), invoice.getRecordedAt(), invoice.getVoidedBy(), invoice.getVoidedAt(),
            invoice.getVoidReason(), invoice.getLines().stream().map(line -> new Line(invoice, line)).toList());
    }

    public record Line(Long orderLineId, String sku, String productName, String size, String color,
                       int quantity, String unitCost, String lineSubtotal, String estimatedUnitCost,
                       String comparison) {
        public Line(PurchaseOrderInvoice invoice, PurchaseOrderInvoiceLine line) {
            this(line.getOrderLine().getId(), line.getOrderLine().getSku(), line.getOrderLine().getProductName(),
                line.getOrderLine().getVariantSize(), line.getOrderLine().getVariantColor(), line.getQuantity(),
                line.getUnitCost().toPlainString(), PurchaseOrderCosts.amount(line.getUnitCost(), line.getQuantity()),
                line.getOrderLine().getUnitCost() == null ? null : line.getOrderLine().getUnitCost().toPlainString(),
                compare(invoice, line));
        }

        private static String compare(PurchaseOrderInvoice invoice, PurchaseOrderInvoiceLine line) {
            BigDecimal estimate = line.getOrderLine().getUnitCost();
            String orderCurrency = invoice.getPurchaseOrder().getCostCurrency();
            if (estimate == null || orderCurrency == null) return "UNKNOWN";
            if (!invoice.getCurrency().equals(orderCurrency)) return "CURRENCY_MISMATCH";
            int difference = line.getUnitCost().compareTo(estimate);
            return difference > 0 ? "ABOVE" : difference < 0 ? "BELOW" : "MATCH";
        }
    }

    public record CreateRequest(
        @NotBlank @Size(max = 36) String requestKey,
        @NotBlank @Size(max = 100) String invoiceNumber,
        @NotNull LocalDate invoiceDate,
        @NotBlank @Size(max = 3) String currency,
        @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid CreateLine> lines
    ) {}

    public record CreateLine(
        @NotNull @Positive Long orderLineId,
        @NotNull @Positive @Max(Integer.MAX_VALUE) BigDecimal quantity,
        @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal unitCost
    ) {}

    public record VoidRequest(@NotBlank @Size(max = 500) String reason) {}

    public record ReconciliationLine(
        Long orderLineId, String sku, int orderedQuantity, int receivedQuantity, String invoicedQuantity,
        String uninvoicedReceivedQuantity, boolean exceedsReceived, boolean exceedsOrdered
    ) {}

    public record DiscrepancyLine(
        long orderId, String supplier, String orderStatus, long orderLineId, String sku, String productName,
        String size, String color, int orderedQuantity, int receivedQuantity, String invoicedQuantity,
        boolean exceedsReceived, boolean exceedsOrdered, String estimateCurrency, String estimatedUnitCost,
        String minComparableUnitCost, String maxComparableUnitCost, boolean belowEstimate, boolean aboveEstimate,
        boolean unknownEstimate, boolean currencyMismatch
    ) {
        public DiscrepancyLine(Object[] row) {
            this(((Number) row[0]).longValue(), (String) row[1], (String) row[2],
                ((Number) row[3]).longValue(), (String) row[4], (String) row[5], (String) row[6], (String) row[7],
                ((Number) row[8]).intValue(), ((Number) row[9]).intValue(), integer(row[10]).toString(),
                integer(row[10]).compareTo(BigInteger.valueOf(((Number) row[9]).longValue())) > 0,
                integer(row[10]).compareTo(BigInteger.valueOf(((Number) row[8]).longValue())) > 0,
                (String) row[11], decimal(row[12]), decimal(row[13]), decimal(row[14]),
                row[13] != null && ((BigDecimal) row[13]).compareTo((BigDecimal) row[12]) < 0,
                row[14] != null && ((BigDecimal) row[14]).compareTo((BigDecimal) row[12]) > 0,
                ((Number) row[15]).intValue() != 0, ((Number) row[16]).intValue() != 0);
        }

        private static BigInteger integer(Object value) {
            return ((BigDecimal) value).toBigIntegerExact();
        }

        private static String decimal(Object value) {
            return value == null ? null : ((BigDecimal) value).toPlainString();
        }
    }
}
