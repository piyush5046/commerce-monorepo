package com.example.commerce.controller;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.ProductPriceHistoryResponseDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.service.ProductService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/products")
@CrossOrigin(origins = "http://localhost:4200")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    public List<ProductResponseDTO> listProducts() {
        return productService.getAllProducts();
    }

    @GetMapping("/search")
    public ProductSearchResponse searchProducts(
        @RequestParam(required = false) String q,
        @RequestParam(required = false) BigDecimal minPrice,
        @RequestParam(required = false) BigDecimal maxPrice,
        @RequestParam(defaultValue = "false") boolean inStock,
        @RequestParam(required = false) Long categoryId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "name_asc") String sort
    ) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or page size");
        }
        if ((q != null && q.length() > 100)
            || (minPrice != null && minPrice.signum() < 0)
            || (categoryId != null && categoryId <= 0)
            || (maxPrice != null && maxPrice.signum() < 0)
            || (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid search or price range");
        }
        Sort ordering = switch (sort) {
            case "name_asc" -> Sort.by("name").ascending();
            case "name_desc" -> Sort.by("name").descending();
            case "price_asc" -> Sort.by("price").ascending();
            case "price_desc" -> Sort.by("price").descending();
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sort order");
        };
        Page<ProductResponseDTO> result = productService.searchProducts(
            q, minPrice, maxPrice, inStock, categoryId, PageRequest.of(page, size, ordering.and(Sort.by("id")))
        );
        return new ProductSearchResponse(
            result.getContent(), result.getNumber(), result.getSize(),
            result.getTotalElements(), result.getTotalPages()
        );
    }

    public record ProductSearchResponse(
        List<ProductResponseDTO> products, int page, int size, long totalElements, int totalPages
    ) {}

    @GetMapping("/{id}")
    public ProductResponseDTO getProduct(@PathVariable Long id) {
        return productService.getProductById(id);
    }

    @GetMapping("/{id}/price-history")
    public ProductPriceHistoryResponseDTO getPriceHistory(@PathVariable Long id) {
        return productService.getPriceHistory(id);
    }

    @GetMapping("/{id}/variants")
    public List<ProductResponseDTO> getVariants(@PathVariable Long id) {
        return productService.getVariants(id);
    }

    @PostMapping("/{id}/variants")
    public ResponseEntity<ProductResponseDTO> createVariant(
        @PathVariable Long id, @Valid @RequestBody ProductVariantRequestDTO request
    ) {
        ProductResponseDTO created = productService.createVariant(id, request);
        return ResponseEntity.created(URI.create("/api/products/" + created.id())).body(created);
    }

    @PutMapping("/{id}/variants/{variantId}")
    public ProductResponseDTO updateVariant(
        @PathVariable Long id, @PathVariable Long variantId, @Valid @RequestBody ProductVariantRequestDTO request
    ) {
        return productService.updateVariant(id, variantId, request);
    }

    @PostMapping
    public ResponseEntity<ProductResponseDTO> createProduct(@Valid @RequestBody ProductRequestDTO request) {
        ProductResponseDTO created = productService.createProduct(request);
        return ResponseEntity
            .created(URI.create("/api/products/" + created.id()))
            .body(created);
    }

    @PutMapping("/{id}")
    public ProductResponseDTO updateProduct(
        @PathVariable Long id,
        @Valid @RequestBody ProductRequestDTO request
    ) {
        return productService.updateProduct(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProduct(@PathVariable Long id) {
        productService.deleteProduct(id);
        return ResponseEntity.noContent().build();
    }
}