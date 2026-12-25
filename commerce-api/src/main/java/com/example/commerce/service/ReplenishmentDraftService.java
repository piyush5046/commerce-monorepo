package com.example.commerce.service;

import com.example.commerce.dto.InventoryItemDTO;
import com.example.commerce.dto.PurchaseOrderDTO;
import com.example.commerce.dto.ReplenishmentDraftDTO;
import com.example.commerce.entity.ReplenishmentDraft;
import com.example.commerce.entity.ReplenishmentDraftLine;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ReplenishmentDraftRepository;
import com.example.commerce.repository.SupplierRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.util.PurchaseOrderCosts;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class ReplenishmentDraftService {
    private final ReplenishmentDraftRepository drafts;
    private final SupplierRepository suppliers;
    private final UserRepository users;
    private final InventoryService inventory;
    private final PurchaseOrderService purchaseOrders;

    public ReplenishmentDraftService(ReplenishmentDraftRepository drafts, SupplierRepository suppliers,
                                     UserRepository users, InventoryService inventory, PurchaseOrderService purchaseOrders) {
        this.drafts = drafts;
        this.suppliers = suppliers;
        this.users = users;
        this.inventory = inventory;
        this.purchaseOrders = purchaseOrders;
    }

    public Page<ReplenishmentDraftDTO.Summary> list(String actor, Pageable pageable) {
        return drafts.findByOwnerId(ownerId(actor), pageable).map(ReplenishmentDraftDTO.Summary::new);
    }

    public ReplenishmentDraftDTO get(String actor, Long id) {
        return detail(drafts.findByIdAndOwnerId(id, ownerId(actor))
            .orElseThrow(() -> new ResourceNotFoundException("Draft not found")));
    }

    @Transactional
    public ReplenishmentDraftDTO create(String actor, ReplenishmentDraftDTO.Create request) {
        var supplier = suppliers.findById(request.supplierId())
            .orElseThrow(() -> new ResourceNotFoundException("Supplier not found"));
        var draft = new ReplenishmentDraft(ownerId(actor), supplier);
        String currency = validateCosts(request.costCurrency(), request.lines());
        draft.setCostCurrency(currency);
        replaceLines(draft, request.lines(), true);
        return detail(drafts.saveAndFlush(draft));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReplenishmentDraftDTO update(String actor, Long id, ReplenishmentDraftDTO.Update request) {
        ReplenishmentDraft draft = lock(actor, id);
        ensureEditable(draft, request.expectedRevision());
        boolean updateCosts = Boolean.TRUE.equals(request.updateCosts());
        if (updateCosts) {
            draft.setCostCurrency(validateCosts(request.costCurrency(), request.lines()));
        } else if (request.costCurrency() != null || request.lines().stream().anyMatch(line -> line.unitCost() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Set updateCosts when changing cost estimates");
        }
        replaceLines(draft, request.lines(), updateCosts);
        draft.edited();
        drafts.flush();
        return detail(draft);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(String actor, Long id, Long expectedRevision) {
        ReplenishmentDraft draft = lock(actor, id);
        ensureEditable(draft, expectedRevision);
        drafts.delete(draft);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PurchaseOrderDTO convert(String actor, Long id, long expectedRevision) {
        ReplenishmentDraft draft = lock(actor, id);
        if (draft.getRevision() != expectedRevision) throw conflict("Draft changed. Refresh and try again.");
        if (draft.getPurchaseOrderId() != null) return purchaseOrders.get(draft.getPurchaseOrderId());
        if (draft.getLines().stream().anyMatch(line -> line.getQuantity() == null)) {
            throw conflict("Enter a quantity for every SKU before creating an order.");
        }
        var lines = draft.getLines().stream()
            .map(line -> new PurchaseOrderDTO.CreateLine(line.getProductId(), BigDecimal.valueOf(line.getQuantity()), line.getUnitCost()))
            .toList();
        PurchaseOrderDTO order = purchaseOrders.create(
            new PurchaseOrderDTO.CreateRequest(null, lines, null, draft.getSupplier().getId(), draft.getCostCurrency()));
        draft.converted(order.id());
        return order;
    }

    private String validateCosts(String currency, List<ReplenishmentDraftDTO.LineInput> lines) {
        String normalized = PurchaseOrderCosts.currency(currency);
        PurchaseOrderCosts.requireCurrency(normalized, lines.stream()
            .map(line -> PurchaseOrderCosts.unitCost(line.unitCost())).toList());
        return normalized;
    }

    private void replaceLines(ReplenishmentDraft draft, List<ReplenishmentDraftDTO.LineInput> requested, boolean updateCosts) {
        var ids = new HashSet<Long>();
        for (var line : requested) {
            if (!ids.add(line.productId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate SKU");
            quantity(line.quantity());
        }
        Map<Long, ReplenishmentDraftLine> existing = draft.getLines().stream()
            .collect(Collectors.toMap(ReplenishmentDraftLine::getProductId, line -> line));
        Map<Long, InventoryItemDTO> items = inventory.itemsByIds(requested.stream()
            .map(ReplenishmentDraftDTO.LineInput::productId).filter(id -> !existing.containsKey(id)).toList());
        for (var line : requested) {
            if (!existing.containsKey(line.productId()) && !items.containsKey(line.productId())) {
                throw new ResourceNotFoundException("SKU not found with id: " + line.productId());
            }
        }
        draft.getLines().removeIf(line -> !ids.contains(line.getProductId()));
        for (var line : requested) {
            ReplenishmentDraftLine saved = existing.get(line.productId());
            if (saved == null) {
                InventoryItemDTO item = items.get(line.productId());
                saved = new ReplenishmentDraftLine(item.id(), item.sku(), item.name(), item.size(), item.color(),
                    quantity(line.quantity()));
                draft.addLine(saved);
            } else saved.setQuantity(quantity(line.quantity()));
            if (updateCosts) saved.setUnitCost(PurchaseOrderCosts.unitCost(line.unitCost()));
        }
    }

    private Integer quantity(BigDecimal value) {
        if (value == null) return null;
        try {
            int result = value.intValueExact();
            if (result > 0) return result;
        } catch (ArithmeticException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be a positive whole number", error);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be a positive whole number");
    }

    private ReplenishmentDraftDTO detail(ReplenishmentDraft draft) {
        return new ReplenishmentDraftDTO(draft,
            inventory.itemsByIds(draft.getLines().stream().map(ReplenishmentDraftLine::getProductId).toList()));
    }

    private ReplenishmentDraft lock(String actor, Long id) {
        return drafts.findOwnedForUpdate(id, ownerId(actor))
            .orElseThrow(() -> new ResourceNotFoundException("Draft not found"));
    }

    private long ownerId(String actor) {
        return users.findByEmailIgnoreCase(actor).orElseThrow(
            () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found")).getId();
    }

    private void ensureEditable(ReplenishmentDraft draft, long expectedRevision) {
        if (draft.getPurchaseOrderId() != null) throw conflict("Draft has already been converted.");
        if (draft.getRevision() != expectedRevision) throw conflict("Draft changed. Refresh and try again.");
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
