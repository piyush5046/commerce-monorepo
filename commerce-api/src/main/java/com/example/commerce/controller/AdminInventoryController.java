package com.example.commerce.controller;

import com.example.commerce.dto.InventoryItemDTO;
import com.example.commerce.entity.InventoryMovement;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.service.InventoryMovementService;
import com.example.commerce.service.InventoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/inventory")
@CrossOrigin(origins = "http://localhost:4200")
public class AdminInventoryController {
    private static final Set<String> STATUSES = Set.of("all", "out_of_stock", "low_stock", "in_stock", "reorder");
    private final InventoryService inventoryService;
    private final InventoryMovementService movementService;

    public AdminInventoryController(InventoryService inventoryService, InventoryMovementService movementService) {
        this.inventoryService = inventoryService;
        this.movementService = movementService;
    }

    @GetMapping("/movements")
    public MovementPage movements(
        @RequestParam(required = false) Long productId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        if ((productId != null && productId <= 0) || page < 0 || size < 1 || size > 100
            || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid movement filter or page");
        }
        Page<Movement> result = movementService.list(productId, PageRequest.of(page, size, Sort.by("id").descending()))
            .map(Movement::new);
        return new MovementPage(result.getContent(), result.getNumber(), result.getSize(),
            result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping
    public InventoryPage list(
        @RequestParam(defaultValue = "all") String status,
        @RequestParam(defaultValue = "5") int threshold,
        @RequestParam(defaultValue = "") String q,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        if (!STATUSES.contains(status) || threshold < 1 || q.length() > 100
            || page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid inventory filter or page");
        }
        Page<InventoryItemDTO> result = inventoryService.list(status, threshold, q,
            PageRequest.of(page, size, Sort.by("stockQuantity").and(Sort.by("id"))));
        return new InventoryPage(result.getContent(), result.getNumber(), result.getSize(),
            result.getTotalElements(), result.getTotalPages());
    }

    @PutMapping("/{id}")
    public InventoryItemDTO update(@PathVariable Long id, @Valid @RequestBody StockUpdate request) {
        return inventoryService.update(id, wholeStock(request.expectedStock()), wholeStock(request.stockQuantity()));
    }

    @PutMapping("/{id}/reorder-point")
    public InventoryItemDTO updateReorderPoint(@PathVariable Long id, @Valid @RequestBody ReorderPointUpdate request) {
        if (request.enabled() != (request.reorderPoint() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a reorder point only when enabled");
        }
        Integer expected = request.expectedReorderPoint() == null ? null : wholeStock(request.expectedReorderPoint());
        Integer point = request.reorderPoint() == null ? null : wholeStock(request.reorderPoint());
        return inventoryService.updateReorderPoint(id, expected, point);
    }

    @PutMapping("/{id}/replenishment-target")
    public InventoryItemDTO updateReplenishmentTarget(@PathVariable Long id, @Valid @RequestBody TargetUpdate request) {
        if (request.enabled() != (request.replenishmentTarget() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a target only when enabled");
        }
        Integer expected = request.expectedTarget() == null ? null : wholeStock(request.expectedTarget());
        Integer target = request.replenishmentTarget() == null ? null : wholeStock(request.replenishmentTarget());
        return inventoryService.updateReplenishmentTarget(id, expected, target);
    }

    @PutMapping("/{id}/preferred-supplier")
    public InventoryItemDTO updatePreferredSupplier(@PathVariable Long id, @Valid @RequestBody PreferredSupplierUpdate request) {
        if (request.enabled() != (request.supplierId() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a supplier only when enabled");
        }
        return inventoryService.updatePreferredSupplier(id, request.expectedSupplierId(), request.supplierId());
    }

    private int wholeStock(BigDecimal value) {
        try {
            return value.intValueExact();
        } catch (ArithmeticException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Stock quantities, reorder points, and targets must be whole numbers", error);
        }
    }

    public record InventoryPage(
        List<InventoryItemDTO> items, int page, int size, long totalElements, int totalPages
    ) {}

    public record Movement(long id, long productId, String sku, String productName, int previousStock,
        int newStock, long change, InventoryMovementReason reason, Long orderId, String orderNumber, Long purchaseOrderId, Long cycleCountId, Long purchaseOrderReceiptId,
        String actor, Instant createdAt) {
        public Movement(InventoryMovement movement) {
            this(movement.getId(), movement.getProductId(), movement.getSku(), movement.getProductName(),
                movement.getPreviousStock(), movement.getNewStock(),
                (long) movement.getNewStock() - movement.getPreviousStock(), movement.getReason(),
                movement.getOrderId(), movement.getOrderNumber(), movement.getPurchaseOrderId(), movement.getCycleCountId(),
                movement.getPurchaseOrderReceiptId(),
                movement.getActor(), movement.getCreatedAt());
        }
    }

    public record MovementPage(List<Movement> items, int page, int size, long totalElements, int totalPages) {}

    public record StockUpdate(
        @NotNull @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal expectedStock,
        @NotNull @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal stockQuantity
    ) {}

    public record ReorderPointUpdate(
        @NotNull Boolean enabled,
        @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal expectedReorderPoint,
        @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal reorderPoint
    ) {}

    public record TargetUpdate(
        @NotNull Boolean enabled,
        @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal expectedTarget,
        @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal replenishmentTarget
    ) {}

    public record PreferredSupplierUpdate(
        @NotNull Boolean enabled,
        @Positive Long expectedSupplierId,
        @Positive Long supplierId
    ) {}
}
