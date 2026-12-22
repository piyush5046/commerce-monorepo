package com.example.commerce.service;

import com.example.commerce.dto.InventoryItemDTO;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class InventoryService {
    private final ProductRepository products;
    private final StockAlertService stockAlerts;
    private final InventoryMovementService movements;

    public InventoryService(ProductRepository products, StockAlertService stockAlerts, InventoryMovementService movements) {
        this.products = products;
        this.stockAlerts = stockAlerts;
        this.movements = movements;
    }

    public Page<InventoryItemDTO> list(String status, int threshold, String query, Pageable pageable) {
        String pattern = "%" + query.trim().toLowerCase(Locale.ROOT)
            .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return products.findInventory(status, threshold, pattern, pageable).map(InventoryItemDTO::new);
    }

    @Transactional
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
        return new InventoryItemDTO(product);
    }
}
