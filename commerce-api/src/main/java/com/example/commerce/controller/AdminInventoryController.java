package com.example.commerce.controller;

import com.example.commerce.dto.InventoryItemDTO;
import com.example.commerce.service.InventoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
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
public class AdminInventoryController {
    private static final Set<String> STATUSES = Set.of("all", "out_of_stock", "low_stock", "in_stock");
    private final InventoryService inventoryService;

    public AdminInventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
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

    private int wholeStock(BigDecimal value) {
        try {
            return value.intValueExact();
        } catch (ArithmeticException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stock quantities must be whole numbers", error);
        }
    }

    public record InventoryPage(
        List<InventoryItemDTO> items, int page, int size, long totalElements, int totalPages
    ) {}

    public record StockUpdate(
        @NotNull @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal expectedStock,
        @NotNull @PositiveOrZero @Max(Integer.MAX_VALUE) BigDecimal stockQuantity
    ) {}
}
