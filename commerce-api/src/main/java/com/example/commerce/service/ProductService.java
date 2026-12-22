package com.example.commerce.service;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.CategoryResponseDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.ProductReviewStatus;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.CategoryRepository;
import com.example.commerce.repository.ProductReviewRepository;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductReviewRepository reviewRepository;
    private final StockAlertService stockAlertService;
    private final CategoryRepository categoryRepository;

    public ProductService(
        ProductRepository productRepository,
        ProductReviewRepository reviewRepository,
        StockAlertService stockAlertService,
        CategoryRepository categoryRepository
    ) {
        this.productRepository = productRepository;
        this.reviewRepository = reviewRepository;
        this.stockAlertService = stockAlertService;
        this.categoryRepository = categoryRepository;
    }

    public List<ProductResponseDTO> getAllProducts() {
        List<Product> products = productRepository.findAll();
        Map<Long, ProductReviewRepository.RatingSummary> summaries = ratingSummaries(products);
        return products.stream()
            .map(product -> toResponseDTO(product, summaries.get(product.getId())))
            .toList();
    }

    public Page<ProductResponseDTO> searchProducts(
        String query,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        boolean inStock,
        Long categoryId,
        Pageable pageable
    ) {
        Specification<Product> filters = (root, criteriaQuery, builder) -> {
            var predicates = new ArrayList<Predicate>();
            if (query != null && !query.isBlank()) {
                String escaped = query.trim().toLowerCase(Locale.ROOT)
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_");
                String pattern = "%" + escaped + "%";
                predicates.add(builder.or(
                    builder.like(builder.lower(root.get("name")), pattern, '!'),
                    builder.like(builder.lower(root.get("sku")), pattern, '!')
                ));
            }
            if (minPrice != null) predicates.add(builder.greaterThanOrEqualTo(root.get("price"), minPrice));
            if (maxPrice != null) predicates.add(builder.lessThanOrEqualTo(root.get("price"), maxPrice));
            if (inStock) predicates.add(builder.greaterThan(root.get("stockQuantity"), 0));
            if (categoryId != null) predicates.add(builder.equal(root.get("category").get("id"), categoryId));
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        Page<Product> products = productRepository.findAll(filters, pageable);
        Map<Long, ProductReviewRepository.RatingSummary> summaries = ratingSummaries(products.getContent());
        return products.map(product -> toResponseDTO(product, summaries.get(product.getId())));
    }

    public ProductResponseDTO getProductById(Long id) {
        Product product = findProductOrThrow(id);
        return toResponseDTO(product, ratingSummaries(List.of(product)).get(product.getId()));
    }

    @Transactional
    public ProductResponseDTO createProduct(ProductRequestDTO request) {
        String normalizedSku = request.sku().trim();
        if (productRepository.existsBySku(normalizedSku)) {
            throw new DataIntegrityViolationException("Duplicate SKU: " + normalizedSku);
        }

        Product product = new Product();
        product.setSku(normalizedSku);
        product.setName(request.name().trim());
        product.setPrice(request.price());
        product.setStockQuantity(request.stockQuantity());
        product.setDescription(normalizeOptional(request.description()));
        product.setImageUrl(normalizeOptional(request.imageUrl()));
        applyCategory(product, request);

        Product saved = productRepository.save(product);
        return toResponseDTO(saved, null);
    }

    @Transactional
    public ProductResponseDTO updateProduct(Long id, ProductRequestDTO request) {
        Product existing = productRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        String normalizedSku = request.sku().trim();

        if (productRepository.existsBySkuAndIdNot(normalizedSku, id)) {
            throw new DataIntegrityViolationException("Duplicate SKU: " + normalizedSku);
        }

        int previousStock = existing.getStockQuantity();
        existing.setSku(normalizedSku);
        existing.setName(request.name().trim());
        existing.setPrice(request.price());
        existing.setStockQuantity(request.stockQuantity());
        if (request.description() != null) existing.setDescription(normalizeOptional(request.description()));
        if (request.imageUrl() != null) existing.setImageUrl(normalizeOptional(request.imageUrl()));
        applyCategory(existing, request);
        if (previousStock == 0 && request.stockQuantity() > 0) {
            stockAlertService.notifyBackInStock(id);
        }

        return toResponseDTO(existing, ratingSummaries(List.of(existing)).get(existing.getId()));
    }

    @Transactional
    public void deleteProduct(Long id) {
        Product existing = findProductOrThrow(id);
        productRepository.delete(existing);
    }

    private Product findProductOrThrow(Long id) {
        return productRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
    }

    private String normalizeOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void applyCategory(Product product, ProductRequestDTO request) {
        if (request.categoryId() != null && Boolean.TRUE.equals(request.clearCategory())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot set and clear a category together");
        }
        if (request.categoryId() != null) {
            product.setCategory(categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + request.categoryId())));
        } else if (Boolean.TRUE.equals(request.clearCategory())) {
            product.setCategory(null);
        }
    }

    private Map<Long, ProductReviewRepository.RatingSummary> ratingSummaries(List<Product> products) {
        if (products.isEmpty()) return Map.of();
        List<Long> productIds = products.stream().map(Product::getId).toList();
        return reviewRepository.summarizeByProductIds(
                ProductReviewStatus.APPROVED,
                productIds
            ).stream()
            .collect(Collectors.toMap(
                ProductReviewRepository.RatingSummary::getProductId,
                summary -> summary
            ));
    }

    private ProductResponseDTO toResponseDTO(
        Product product,
        ProductReviewRepository.RatingSummary summary
    ) {
        return new ProductResponseDTO(
            product.getId(),
            product.getSku(),
            product.getName(),
            product.getPrice(),
            product.getStockQuantity(),
            summary == null || summary.getAverageRating() == null ? 0 : summary.getAverageRating(),
            summary == null ? 0 : summary.getReviewCount(),
            product.getDescription(),
            product.getImageUrl(),
            product.getCategory() == null ? null : new CategoryResponseDTO(product.getCategory())
        );
    }
}