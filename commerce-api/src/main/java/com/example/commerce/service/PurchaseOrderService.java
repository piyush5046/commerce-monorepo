package com.example.commerce.service;

import com.example.commerce.dto.PurchaseOrderDTO;
import com.example.commerce.entity.PurchaseOrder;
import com.example.commerce.entity.PurchaseOrderFollowUp;
import com.example.commerce.entity.PurchaseOrderLine;
import com.example.commerce.entity.PurchaseOrderReceipt;
import com.example.commerce.entity.PurchaseOrderStatus;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.PurchaseOrderFollowUpRepository;
import com.example.commerce.repository.PurchaseOrderReceiptRepository;
import com.example.commerce.repository.PurchaseOrderRepository;
import com.example.commerce.repository.SupplierRepository;
import com.example.commerce.util.PurchaseOrderCosts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class PurchaseOrderService {
    private final PurchaseOrderRepository orders;
    private final PurchaseOrderReceiptRepository receipts;
    private final ProductRepository products;
    private final InventoryMovementService movements;
    private final StockAlertService stockAlerts;
    private final NotificationOutboxService notifications;
    private final PurchaseOrderFollowUpRepository followUps;
    private final SupplierRepository suppliers;

    public PurchaseOrderService(PurchaseOrderRepository orders, PurchaseOrderReceiptRepository receipts,
                                ProductRepository products, InventoryMovementService movements,
                                StockAlertService stockAlerts, NotificationOutboxService notifications,
                                PurchaseOrderFollowUpRepository followUps, SupplierRepository suppliers) {
        this.orders = orders;
        this.receipts = receipts;
        this.products = products;
        this.movements = movements;
        this.stockAlerts = stockAlerts;
        this.notifications = notifications;
        this.followUps = followUps;
        this.suppliers = suppliers;
    }

    public Page<PurchaseOrderDTO.Summary> list(Pageable pageable) {
        return orders.findAll(pageable).map(PurchaseOrderDTO.Summary::new);
    }

    public Page<PurchaseOrderDTO.Summary> overdue(Pageable pageable) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Pageable ordered = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
            Sort.by("expectedArrivalDate").and(Sort.by("id")));
        return orders.findOverdue(today, ordered).map(order -> new PurchaseOrderDTO.Summary(order, today));
    }

    public Page<PurchaseOrderDTO.Summary> followUpDue(Pageable pageable) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Pageable ordered = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
            Sort.by("nextFollowUpDate").and(Sort.by("id")));
        return orders.findFollowUpDue(today, ordered).map(order -> new PurchaseOrderDTO.Summary(order, today));
    }

    public PurchaseOrderDTO get(Long id) {
        return new PurchaseOrderDTO(find(id));
    }

    public Page<PurchaseOrderDTO.Incoming> incoming(Long productId, Pageable pageable) {
        if (!products.existsById(productId)) {
            throw new ResourceNotFoundException("Product not found with id: " + productId);
        }

        return orders.findIncoming(productId, pageable)
            .map(row -> new PurchaseOrderDTO.Incoming((PurchaseOrder) row[0], ((Number) row[1]).intValue()));
    }

    public PurchaseOrderDTO.CostSuggestionResponse costSuggestion(Long supplierId, Long productId) {
        validateCostLookup(supplierId, productId);
        var matches = orders.findLatestCost(supplierId, productId, PageRequest.of(0, 1));
        if (matches.isEmpty()) return new PurchaseOrderDTO.CostSuggestionResponse(null);
        return new PurchaseOrderDTO.CostSuggestionResponse(toCostSuggestion(matches.get(0)));
    }

    public Page<PurchaseOrderDTO.CostSuggestion> costHistory(Long supplierId, Long productId, Pageable pageable) {
        validateCostLookup(supplierId, productId);
        return orders.findCostHistory(supplierId, productId,
            PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())).map(this::toCostSuggestion);
    }

    private void validateCostLookup(Long supplierId, Long productId) {
        if (!suppliers.existsById(supplierId)) {
            throw new ResourceNotFoundException("Supplier not found with id: " + supplierId);
        }
        if (!products.existsById(productId)) {
            throw new ResourceNotFoundException("Product not found with id: " + productId);
        }
    }

    private PurchaseOrderDTO.CostSuggestion toCostSuggestion(PurchaseOrderRepository.CostSuggestion match) {
        return new PurchaseOrderDTO.CostSuggestion(
            match.getOrderId(), match.getCreatedAt(), match.getCurrency(),
            match.getUnitCost().toPlainString(), match.getStatus());
    }

    public Page<PurchaseOrderDTO.Receipt> receipts(Long id, Pageable pageable) {
        find(id);
        return receipts.findByPurchaseOrderId(id, pageable).map(PurchaseOrderDTO.Receipt::new);
    }

    public Page<PurchaseOrderDTO.FollowUp> followUps(Long id, Pageable pageable) {
        find(id);
        return followUps.findByPurchaseOrderId(id, pageable).map(PurchaseOrderDTO.FollowUp::new);
    }

    @Transactional
    public PurchaseOrderDTO.FollowUp addFollowUp(Long id, PurchaseOrderDTO.FollowUpRequest request) {
        PurchaseOrder order = find(id);
        return new PurchaseOrderDTO.FollowUp(followUps.saveAndFlush(new PurchaseOrderFollowUp(
            order, request.note().strip(), InventoryMovementService.currentActor())));
    }

    @Transactional
    public PurchaseOrderDTO create(PurchaseOrderDTO.CreateRequest request) {
        String costCurrency = PurchaseOrderCosts.currency(request.costCurrency());
        var costs = request.lines().stream().map(line -> PurchaseOrderCosts.unitCost(line.unitCost())).toList();
        PurchaseOrderCosts.requireCurrency(costCurrency, costs);
        boolean hasName = request.supplier() != null && !request.supplier().isBlank();
        if (hasName == (request.supplierId() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a supplier name or supplier ID");
        }
        String supplierName;
        if (request.supplierId() != null) {
            var supplier = suppliers.findByIdForUpdate(request.supplierId())
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found"));
            if (!supplier.isActive()) throw conflict("Supplier is archived");
            supplierName = supplier.getName();
        } else {
            supplierName = request.supplier().strip();
        }
        PurchaseOrder order = new PurchaseOrder(supplierName, request.supplierId(), InventoryMovementService.currentActor());
        order.setCostCurrency(costCurrency);
        validateDate(request.expectedArrivalDate(), "Arrival");
        order.setExpectedArrivalDate(request.expectedArrivalDate());
        var productIds = new HashSet<Long>();
        for (var requested : request.lines()) {
            if (!productIds.add(requested.productId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A SKU can appear only once");
            }
            int quantity = whole(requested.quantity());
            var product = products.findById(requested.productId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + requested.productId()));
            order.addLine(new PurchaseOrderLine(product, quantity, PurchaseOrderCosts.unitCost(requested.unitCost())));
        }
        return new PurchaseOrderDTO(orders.saveAndFlush(order));
    }

    @Transactional
    public PurchaseOrderDTO updateArrival(Long id, PurchaseOrderDTO.ArrivalUpdate request) {
        if (request.enabled() != (request.expectedArrivalDate() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide an arrival date only when enabled");
        }
        validateDate(request.expectedDate(), "Arrival");
        validateDate(request.expectedArrivalDate(), "Arrival");
        PurchaseOrder order = lock(id);
        if (order.getStatus() == PurchaseOrderStatus.RECEIVED || order.getStatus() == PurchaseOrderStatus.CANCELLED) {
            throw conflict("Purchase order is closed");
        }
        if (!Objects.equals(order.getExpectedArrivalDate(), request.expectedDate())) {
            throw conflict("Expected arrival date changed. Refresh and try again.");
        }
        if (!Objects.equals(order.getExpectedArrivalDate(), request.expectedArrivalDate())) {
            order.incrementArrivalDateGeneration();
            order.setExpectedArrivalDate(request.expectedArrivalDate());
            notifications.cancelPendingPurchaseOrderAlerts(id);
        }
        return new PurchaseOrderDTO(order);
    }

    @Transactional
    public PurchaseOrderDTO updateFollowUpReminder(Long id, PurchaseOrderDTO.FollowUpReminderUpdate request) {
        if (request.enabled() != (request.nextFollowUpDate() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a follow-up date only when enabled");
        }
        validateDate(request.expectedDate(), "Follow-up");
        validateDate(request.nextFollowUpDate(), "Follow-up");
        PurchaseOrder order = lock(id);
        if (order.getStatus() == PurchaseOrderStatus.RECEIVED || order.getStatus() == PurchaseOrderStatus.CANCELLED) {
            throw conflict("Purchase order is closed");
        }
        if (!Objects.equals(order.getNextFollowUpDate(), request.expectedDate())) {
            throw conflict("Follow-up date changed. Refresh and try again.");
        }
        if (!Objects.equals(order.getNextFollowUpDate(), request.nextFollowUpDate())) {
            order.incrementFollowUpDateGeneration();
            order.setNextFollowUpDate(request.nextFollowUpDate());
            notifications.cancelPendingPurchaseOrderFollowUpAlerts(id);
        }
        return new PurchaseOrderDTO(order);
    }

    private void validateDate(LocalDate date, String label) {
        if (date != null && (date.getYear() < 1000 || date.getYear() > 9999)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + " date must be between years 1000 and 9999");
        }
    }

    @Transactional
    public PurchaseOrderDTO cancel(Long id) {
        PurchaseOrder order = lock(id);
        if (order.getStatus() == PurchaseOrderStatus.RECEIVED) {
            throw conflict("A fully received purchase order cannot be cancelled");
        }
        if (order.getStatus() != PurchaseOrderStatus.CANCELLED) {
            order.cancel(InventoryMovementService.currentActor());
            notifications.cancelPendingPurchaseOrderAlerts(id);
            notifications.cancelPendingPurchaseOrderFollowUpAlerts(id);
        }
        return new PurchaseOrderDTO(order);
    }

    @Transactional
    public PurchaseOrderDTO.Receipt receive(Long id, PurchaseOrderDTO.ReceiveRequest request) {
        String key = canonicalKey(request.requestKey());
        int quantity = whole(request.quantity());
        int expected = whole(request.expectedReceived());
        PurchaseOrder order = lock(id);
        var existing = receipts.findByPurchaseOrderIdAndRequestKey(id, key);
        if (existing.isPresent()) {
            var receipt = existing.get();
            if (!receipt.getLine().getId().equals(request.lineId()) || receipt.getQuantity() != quantity
                || receipt.getExpectedReceived() != expected) {
                throw conflict("Receipt request key was already used for different details");
            }
            return new PurchaseOrderDTO.Receipt(receipt);
        }
        if (order.getStatus() == PurchaseOrderStatus.RECEIVED || order.getStatus() == PurchaseOrderStatus.CANCELLED) {
            throw conflict("Purchase order is closed");
        }
        PurchaseOrderLine line = order.getLines().stream().filter(item -> item.getId().equals(request.lineId()))
            .findFirst().orElseThrow(() -> new ResourceNotFoundException("Purchase order line not found"));
        if (line.getReceivedQuantity() != expected) {
            throw conflict("Received quantity changed. Refresh and try again.");
        }
        if (quantity > line.getOrderedQuantity() - line.getReceivedQuantity()) {
            throw conflict("Quantity exceeds the remaining amount");
        }
        Long productId = line.getProductId();
        Long rootId = products.findRootId(productId).orElseThrow(() -> conflict("SKU no longer exists"));
        var root = products.findByIdForUpdate(rootId).orElseThrow(() -> conflict("SKU no longer exists"));
        var product = rootId.equals(productId) ? root
            : products.findByIdForUpdate(productId).orElseThrow(() -> conflict("SKU no longer exists"));
        int before = product.getStockQuantity();
        if ((long) before + quantity > Integer.MAX_VALUE) {
            throw conflict("Receiving this quantity would exceed the maximum stock");
        }
        product.setStockQuantity(before + quantity);
        line.receive(quantity);
        order.refreshStatus();
        if (order.getStatus() == PurchaseOrderStatus.RECEIVED) {
            notifications.cancelPendingPurchaseOrderAlerts(id);
            notifications.cancelPendingPurchaseOrderFollowUpAlerts(id);
        }
        movements.recordPurchaseReceipt(product, before, order.getId(), InventoryMovementService.currentActor());
        if (before == 0) {
            products.flush();
            stockAlerts.notifyBackInStock(productId);
        }
        return new PurchaseOrderDTO.Receipt(receipts.saveAndFlush(new PurchaseOrderReceipt(
            order, line, key, expected, quantity, InventoryMovementService.currentActor())));
    }

    @Transactional
    public PurchaseOrderDTO.Receipt reverseReceipt(Long id, Long receiptId, PurchaseOrderDTO.ReverseReceiptRequest request) {
        PurchaseOrder order = lock(id);
        PurchaseOrderReceipt receipt = receipts.findByPurchaseOrderIdAndId(id, receiptId)
            .orElseThrow(() -> new ResourceNotFoundException("Purchase receipt not found"));
        String reason = request.reason().strip();
        if (receipt.getReversedAt() != null) {
            if (!reason.equals(receipt.getReversalReason())) {
                throw conflict("Receipt was already reversed with a different reason");
            }
            return new PurchaseOrderDTO.Receipt(receipt);
        }
        PurchaseOrderLine line = receipt.getLine();
        int quantity = receipt.getQuantity();
        if (line.getReceivedQuantity() < quantity) throw conflict("Received quantity is inconsistent");
        Long productId = line.getProductId();
        Long rootId = products.findRootId(productId).orElseThrow(() -> conflict("SKU no longer exists"));
        var root = products.findByIdForUpdate(rootId).orElseThrow(() -> conflict("SKU no longer exists"));
        var product = rootId.equals(productId) ? root
            : products.findByIdForUpdate(productId).orElseThrow(() -> conflict("SKU no longer exists"));
        if (!Objects.equals(product.getSku(), line.getSku())
            || !Objects.equals(product.getVariantSize(), line.getVariantSize())
            || !Objects.equals(product.getVariantColor(), line.getVariantColor())) {
            throw conflict("SKU details changed. Review inventory before correcting the receipt.");
        }
        int before = product.getStockQuantity();
        if (before < quantity) throw conflict("Insufficient available stock to reverse this receipt");
        String actor = InventoryMovementService.currentActor();
        product.setStockQuantity(before - quantity);
        line.reverseReceipt(quantity);
        if (order.getStatus() != PurchaseOrderStatus.CANCELLED) {
            if (order.getStatus() == PurchaseOrderStatus.RECEIVED) {
                order.incrementArrivalDateGeneration();
                order.incrementFollowUpDateGeneration();
            }
            order.refreshStatus();
        }
        receipt.reverse(actor, reason);
        movements.recordPurchaseReceiptReversal(product, before, order.getId(), receipt.getId(), actor);
        return new PurchaseOrderDTO.Receipt(receipt);
    }

    private PurchaseOrder find(Long id) {
        return orders.findById(id).orElseThrow(() -> new ResourceNotFoundException("Purchase order not found"));
    }

    private PurchaseOrder lock(Long id) {
        return orders.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Purchase order not found"));
    }

    private int whole(BigDecimal value) {
        try {
            return value.intValueExact();
        } catch (ArithmeticException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantities must be whole numbers", error);
        }
    }

    private String canonicalKey(String value) {
        try {
            UUID key = UUID.fromString(value);
            if (!key.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException("Invalid UUID");
            return key.toString();
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Receipt request key must be a UUID");
        }
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
