package com.example.commerce.service;

import com.example.commerce.dto.InventoryItemDTO;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Supplier;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.PurchaseOrderRepository;
import com.example.commerce.repository.SupplierRepository;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class InventoryService {
    private final ProductRepository products;
    private final StockAlertService stockAlerts;
    private final InventoryMovementService movements;
    private final LowStockAlertService lowStockAlerts;
    private final PurchaseOrderRepository purchaseOrders;
    private final SupplierRepository suppliers;

    public InventoryService(ProductRepository products, StockAlertService stockAlerts, InventoryMovementService movements,
                            LowStockAlertService lowStockAlerts, PurchaseOrderRepository purchaseOrders,
                            SupplierRepository suppliers) {
        this.products = products;
        this.stockAlerts = stockAlerts;
        this.movements = movements;
        this.lowStockAlerts = lowStockAlerts;
        this.purchaseOrders = purchaseOrders;
        this.suppliers = suppliers;
    }

    public Page<InventoryItemDTO> list(String status, int threshold, String query, Pageable pageable) {
        String pattern = "%" + query.trim().toLowerCase(Locale.ROOT)
            .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        Page<Object[]> result = status.equals("reorder")
            ? products.findReplenishment(pattern, Pageable.ofSize(pageable.getPageSize()).withPage(pageable.getPageNumber()))
            : products.findInventory(status, threshold, pattern, pageable);
        return result.map(row -> new InventoryItemDTO((Product) row[0], ((BigDecimal) row[1]).toBigIntegerExact()));
    }

    public Map<Long, InventoryItemDTO> itemsByIds(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return products.findInventoryByIds(ids).stream().map(row ->
            new InventoryItemDTO((Product) row[0], ((BigDecimal) row[1]).toBigIntegerExact()))
            .collect(Collectors.toMap(InventoryItemDTO::id, item -> item));
    }

    @Transactional
    public InventoryItemDTO updateReorderPoint(Long id, Integer expected, Integer point) {
        var product = products.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        Integer previous = product.getReorderPoint();
        if (!Objects.equals(previous, expected)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Reorder point changed. Refresh and try again.");
        }
        if (!Objects.equals(previous, point)) {
            product.setReorderPoint(point);
            lowStockAlerts.reorderPointChanged(product, previous);
        }
        return item(product);
    }

    @Transactional
    public InventoryItemDTO updateReplenishmentTarget(Long id, Integer expected, Integer target) {
        var product = products.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        if (!Objects.equals(product.getReplenishmentTarget(), expected)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Replenishment target changed. Refresh and try again.");
        }
        product.setReplenishmentTarget(target);
        return item(product);
    }

    @Transactional
    public InventoryItemDTO updatePreferredSupplier(Long id, Long expected, Long supplierId) {
        Supplier supplier = supplierId == null ? null : suppliers.findByIdForUpdate(supplierId)
            .orElseThrow(() -> new ResourceNotFoundException("Supplier not found"));
        if (supplier != null && !supplier.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Supplier is archived");
        }
        var product = products.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        Long current = product.getPreferredSupplier() == null ? null : product.getPreferredSupplier().getId();
        if (!Objects.equals(current, expected)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Preferred supplier changed. Refresh and try again.");
        }
        product.setPreferredSupplier(supplier);
        return item(product);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InventoryItemDTO update(Long id, int expectedStock, int stockQuantity) {
        Long rootId = products.findRootId(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        var root = products.findByIdForUpdate(rootId)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + rootId));
        var product = rootId.equals(id) ? root : products.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        if (product.getStockQuantity() != expectedStock) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock changed. Refresh and try again.");
        }
        product.setStockQuantity(stockQuantity);
        movements.record(product, expectedStock, InventoryMovementReason.ADMIN_ADJUSTMENT, null,
            InventoryMovementService.currentActor());
        if (expectedStock == 0 && stockQuantity > 0) {
            products.flush();
            stockAlerts.notifyBackInStock(id);
        }
        return item(product);
    }

    private InventoryItemDTO item(Product product) {
        return new InventoryItemDTO(product,
            outstanding(java.util.List.of(product.getId())).getOrDefault(product.getId(), BigInteger.ZERO));
    }

    private Map<Long, BigInteger> outstanding(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return purchaseOrders.outstandingByProduct(ids).stream().collect(Collectors.toMap(
            row -> ((Number) row[0]).longValue(),
            row -> ((BigDecimal) row[1]).toBigIntegerExact()
        ));
    }
}
