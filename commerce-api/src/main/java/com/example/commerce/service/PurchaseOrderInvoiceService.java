package com.example.commerce.service;

import com.example.commerce.dto.PurchaseOrderInvoiceDTO;
import com.example.commerce.entity.PurchaseOrder;
import com.example.commerce.entity.PurchaseOrderInvoice;
import com.example.commerce.entity.PurchaseOrderInvoiceLine;
import com.example.commerce.entity.PurchaseOrderLine;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.PurchaseOrderInvoiceRepository;
import com.example.commerce.repository.PurchaseOrderRepository;
import com.example.commerce.util.PurchaseOrderCosts;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class PurchaseOrderInvoiceService {
    private final PurchaseOrderRepository orders;
    private final PurchaseOrderInvoiceRepository invoices;

    public PurchaseOrderInvoiceService(PurchaseOrderRepository orders, PurchaseOrderInvoiceRepository invoices) {
        this.orders = orders;
        this.invoices = invoices;
    }

    public Page<PurchaseOrderInvoiceDTO> list(Long orderId, Pageable pageable) {
        findOrder(orderId);
        return invoices.findByPurchaseOrderId(orderId, pageable).map(PurchaseOrderInvoiceDTO::new);
    }

    public Page<PurchaseOrderInvoiceDTO.DiscrepancyLine> discrepancies(String type, Pageable pageable) {
        return invoices.discrepancyLines(type, pageable).map(PurchaseOrderInvoiceDTO.DiscrepancyLine::new);
    }

    public List<PurchaseOrderInvoiceDTO.ReconciliationLine> reconciliation(Long orderId) {
        PurchaseOrder order = findOrder(orderId);
        Map<Long, BigInteger> quantities = new HashMap<>();
        for (Object[] row : invoices.activeQuantities(orderId)) {
            quantities.put(((Number) row[0]).longValue(), ((BigDecimal) row[1]).toBigIntegerExact());
        }
        return order.getLines().stream().map(line -> {
            BigInteger invoiced = quantities.getOrDefault(line.getId(), BigInteger.ZERO);
            BigInteger received = BigInteger.valueOf(line.getReceivedQuantity());
            return new PurchaseOrderInvoiceDTO.ReconciliationLine(
                line.getId(), line.getSku(), line.getOrderedQuantity(), line.getReceivedQuantity(),
                invoiced.toString(), received.subtract(invoiced).max(BigInteger.ZERO).toString(),
                invoiced.compareTo(received) > 0,
                invoiced.compareTo(BigInteger.valueOf(line.getOrderedQuantity())) > 0
            );
        }).toList();
    }

    @Transactional
    public PurchaseOrderInvoiceDTO create(Long orderId, PurchaseOrderInvoiceDTO.CreateRequest request) {
        String key = canonicalKey(request.requestKey());
        String number = request.invoiceNumber().strip();
        String numberKey = number.toLowerCase(Locale.ROOT);
        if (number.isEmpty() || numberKey.length() > 100 || number.chars().anyMatch(Character::isISOControl)) {
            throw badRequest("Invalid invoice number.");
        }
        if (request.invoiceDate().getYear() < 1000 || request.invoiceDate().getYear() > 9999) {
            throw badRequest("Invoice date must be between years 1000 and 9999.");
        }
        String currency = PurchaseOrderCosts.currency(request.currency());
        Map<Long, RequestedLine> requested = new LinkedHashMap<>();
        for (var line : request.lines()) {
            int quantity;
            try {
                quantity = line.quantity().intValueExact();
            } catch (ArithmeticException error) {
                throw badRequest("Invoice quantities must be whole numbers.");
            }
            if (requested.putIfAbsent(line.orderLineId(),
                new RequestedLine(quantity, PurchaseOrderCosts.unitCost(line.unitCost()))) != null) {
                throw badRequest("Each purchase order line can appear only once.");
            }
        }
        PurchaseOrder order = lockOrder(orderId);
        var existing = invoices.findByPurchaseOrderIdAndRequestKey(orderId, key);
        if (existing.isPresent()) {
            PurchaseOrderInvoice invoice = existing.get();
            if (!sameRequest(invoice, number, request.invoiceDate(), currency, requested)) {
                throw conflict("Invoice request key was already used for different details.");
            }
            return new PurchaseOrderInvoiceDTO(invoice);
        }
        if (invoices.findByPurchaseOrderIdAndActiveNumberKey(orderId, numberKey).isPresent()) {
            throw conflict("An active invoice with this number already exists for this purchase order.");
        }
        Map<Long, PurchaseOrderLine> orderLines = new HashMap<>();
        order.getLines().forEach(line -> orderLines.put(line.getId(), line));
        if (!orderLines.keySet().containsAll(requested.keySet())) {
            throw new ResourceNotFoundException("Purchase order line not found.");
        }
        PurchaseOrderInvoice invoice = new PurchaseOrderInvoice(
            order, key, number, numberKey, request.invoiceDate(), currency, InventoryMovementService.currentActor()
        );
        requested.forEach((lineId, item) -> invoice.addLine(
            new PurchaseOrderInvoiceLine(orderLines.get(lineId), item.quantity(), item.unitCost())
        ));
        return new PurchaseOrderInvoiceDTO(invoices.saveAndFlush(invoice));
    }

    @Transactional
    public PurchaseOrderInvoiceDTO voidInvoice(Long orderId, Long invoiceId, PurchaseOrderInvoiceDTO.VoidRequest request) {
        lockOrder(orderId);
        PurchaseOrderInvoice invoice = invoices.findByPurchaseOrderIdAndId(orderId, invoiceId)
            .orElseThrow(() -> new ResourceNotFoundException("Invoice not found."));
        String reason = request.reason().strip();
        if (invoice.getVoidedAt() != null) {
            if (!invoice.getVoidReason().equals(reason)) throw conflict("Invoice was already voided with another reason.");
            return new PurchaseOrderInvoiceDTO(invoice);
        }
        invoice.voidInvoice(InventoryMovementService.currentActor(), reason);
        invoices.flush();
        return new PurchaseOrderInvoiceDTO(invoice);
    }

    private boolean sameRequest(PurchaseOrderInvoice invoice, String number, java.time.LocalDate date,
                                String currency, Map<Long, RequestedLine> requested) {
        if (!invoice.getInvoiceNumber().equals(number) || !invoice.getInvoiceDate().equals(date)
            || !invoice.getCurrency().equals(currency) || invoice.getLines().size() != requested.size()) return false;
        return invoice.getLines().stream().allMatch(line -> {
            RequestedLine input = requested.get(line.getOrderLine().getId());
            return input != null && input.quantity() == line.getQuantity()
                && input.unitCost().compareTo(line.getUnitCost()) == 0;
        });
    }

    private PurchaseOrder findOrder(Long id) {
        return orders.findById(id).orElseThrow(() -> new ResourceNotFoundException("Purchase order not found."));
    }

    private PurchaseOrder lockOrder(Long id) {
        return orders.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Purchase order not found."));
    }

    private String canonicalKey(String value) {
        try {
            UUID key = UUID.fromString(value);
            if (!key.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException("Invalid UUID");
            return key.toString();
        } catch (IllegalArgumentException error) {
            throw badRequest("Invoice request key must be a UUID.");
        }
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private record RequestedLine(int quantity, BigDecimal unitCost) {}
}
