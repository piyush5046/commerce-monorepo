package com.example.commerce.service;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.CategoryResponseDTO;
import com.example.commerce.dto.ProductPriceHistoryResponseDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.InventoryMovementReason;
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
    private final InventoryMovementService movements;
    private final PriceDropAlertService priceDropAlertService;
    private final ProductPriceHistoryService priceHistoryService;

    public ProductService(
        ProductRepository productRepository,
        ProductReviewRepository reviewRepository,
        StockAlertService stockAlertService,
        CategoryRepository categoryRepository,
        InventoryMovementService movements,
        PriceDropAlertService priceDropAlertService,
        ProductPriceHistoryService priceHistoryService
    ) {
        this.productRepository = productRepository;
        this.reviewRepository = reviewRepository;
        this.stockAlertService = stockAlertService;
        this.categoryRepository = categoryRepository;
        this.movements = movements;
        this.priceDropAlertService = priceDropAlertService;
        this.priceHistoryService = priceHistoryService;
    }

    public List<ProductResponseDTO> getAllProducts() {
        List<Product> products = productRepository.findByParentProductIsNull();
        Map<Long, ProductReviewRepository.RatingSummary> summaries = ratingSummaries(products);
        Map<Long, VariantStats> variants = variantStats(products);
        return products.stream()
            .map(product -> toResponseDTO(product, summaries.get(product.getId()), variants.get(product.getId())))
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
            predicates.add(builder.isNull(root.get("parentProduct")));
            if (query != null && !query.isBlank()) {
                String escaped = query.trim().toLowerCase(Locale.ROOT)
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_");
                String pattern = "%" + escaped + "%";
                var matchingSku = criteriaQuery.subquery(Long.class);
                var variant = matchingSku.from(Product.class);
                matchingSku.select(variant.get("id")).where(
                    builder.equal(variant.get("parentProduct").get("id"), root.get("id")),
                    builder.like(builder.lower(variant.get("sku")), pattern, '!')
                );
                predicates.add(builder.or(
                    builder.like(builder.lower(root.get("name")), pattern, '!'),
                    builder.like(builder.lower(root.get("sku")), pattern, '!'),
                    builder.exists(matchingSku)
                ));
            }
            if (minPrice != null || maxPrice != null) {
                var rootPrices = new ArrayList<Predicate>();
                var variantPrices = new ArrayList<Predicate>();
                var matchingPrice = criteriaQuery.subquery(Long.class);
                var variant = matchingPrice.from(Product.class);
                variantPrices.add(builder.equal(variant.get("parentProduct").get("id"), root.get("id")));
                if (minPrice != null) {
                    rootPrices.add(builder.greaterThanOrEqualTo(root.get("price"), minPrice));
                    variantPrices.add(builder.greaterThanOrEqualTo(variant.get("price"), minPrice));
                }
                if (maxPrice != null) {
                    rootPrices.add(builder.lessThanOrEqualTo(root.get("price"), maxPrice));
                    variantPrices.add(builder.lessThanOrEqualTo(variant.get("price"), maxPrice));
                }
                matchingPrice.select(variant.get("id")).where(variantPrices.toArray(Predicate[]::new));
                predicates.add(builder.or(builder.and(rootPrices.toArray(Predicate[]::new)), builder.exists(matchingPrice)));
            }
            if (inStock) {
                var available = criteriaQuery.subquery(Long.class);
                var variant = available.from(Product.class);
                available.select(variant.get("id")).where(
                    builder.equal(variant.get("parentProduct").get("id"), root.get("id")),
                    builder.greaterThan(variant.get("stockQuantity"), 0)
                );
                predicates.add(builder.or(builder.greaterThan(root.get("stockQuantity"), 0), builder.exists(available)));
            }
            if (categoryId != null) predicates.add(builder.equal(root.get("category").get("id"), categoryId));
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        Page<Product> products = productRepository.findAll(filters, pageable);
        Map<Long, ProductReviewRepository.RatingSummary> summaries = ratingSummaries(products.getContent());
        Map<Long, VariantStats> variants = variantStats(products.getContent());
        return products.map(product -> toResponseDTO(product, summaries.get(product.getId()), variants.get(product.getId())));
    }

    public ProductResponseDTO getProductById(Long id) {
        Product product = findProductOrThrow(id);
        Product root = rootProduct(product);
        return toResponseDTO(product, ratingSummaries(List.of(root)).get(root.getId()), variantStats(List.of(product)).get(product.getId()));
    }

    public List<ProductResponseDTO> getProductsByIds(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        List<Product> products = productRepository.findByIdIn(ids);
        Map<Long, ProductReviewRepository.RatingSummary> summaries = ratingSummaries(products);
        Map<Long, VariantStats> variants = variantStats(products);
        Map<Long, ProductResponseDTO> byId = products.stream().collect(Collectors.toMap(
            Product::getId,
            product -> toResponseDTO(product, summaries.get(product.getId()), variants.get(product.getId()))
        ));
        return ids.stream().filter(byId::containsKey).map(byId::get).toList();
    }

    public ProductPriceHistoryResponseDTO getPriceHistory(Long id) {
        return priceHistoryService.getPriceHistory(findProductOrThrow(id));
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
        priceHistoryService.recordInitialPrice(saved);
        movements.record(saved, 0, InventoryMovementReason.INITIAL_STOCK, null, InventoryMovementService.currentActor());
        return toResponseDTO(saved, null, null);
    }

    @Transactional
    public ProductResponseDTO updateProduct(Long id, ProductRequestDTO request) {
        Product existing = productRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        if (existing.getParentProduct() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use the variant endpoint to update this SKU");
        }
        String normalizedSku = request.sku().trim();

        if (productRepository.existsBySkuAndIdNot(normalizedSku, id)) {
            throw new DataIntegrityViolationException("Duplicate SKU: " + normalizedSku);
        }

        int previousStock = existing.getStockQuantity();
        BigDecimal previousPrice = existing.getPrice();
        existing.setSku(normalizedSku);
        existing.setName(request.name().trim());
        existing.setPrice(request.price());
        existing.setStockQuantity(request.stockQuantity());
        if (request.description() != null) existing.setDescription(normalizeOptional(request.description()));
        if (request.imageUrl() != null) existing.setImageUrl(normalizeOptional(request.imageUrl()));
        applyCategory(existing, request);
        priceHistoryService.recordPriceChange(existing, previousPrice, request.price());
        movements.record(existing, previousStock, InventoryMovementReason.ADMIN_ADJUSTMENT, null,
            InventoryMovementService.currentActor());
        priceDropAlertService.notifyPriceDrop(id, previousPrice, request.price());
        if (previousStock == 0 && request.stockQuantity() > 0) {
            stockAlertService.notifyBackInStock(id);
        }

        return toResponseDTO(existing, ratingSummaries(List.of(existing)).get(existing.getId()), variantStats(List.of(existing)).get(id));
    }

    public List<ProductResponseDTO> getVariants(Long productId) {
        Product root = findRoot(productId);
        var products = new ArrayList<Product>();
        products.add(root);
        products.addAll(productRepository.findByParentProductIdOrderById(productId));
        var summary = ratingSummaries(List.of(root)).get(root.getId());
        VariantStats stats = variantStats(List.of(root)).get(root.getId());
        return products.stream().map(product -> toResponseDTO(product, summary, product == root ? stats : null)).toList();
    }

    @Transactional
    public ProductResponseDTO createVariant(Long productId, ProductVariantRequestDTO request) {
        Product root = lockRoot(productId);
        Product variant = new Product();
        variant.setParentProduct(root);
        applyVariant(variant, root, request);
        Product saved = productRepository.saveAndFlush(variant);
        priceHistoryService.recordInitialPrice(saved);
        movements.record(saved, 0, InventoryMovementReason.INITIAL_STOCK, null, InventoryMovementService.currentActor());
        if (saved.getStockQuantity() > 0) stockAlertService.notifyBackInStock(saved.getId());
        return toResponseDTO(saved, ratingSummaries(List.of(root)).get(productId), null);
    }

    @Transactional
    public ProductResponseDTO updateVariant(Long productId, Long variantId, ProductVariantRequestDTO request) {
        Product root = lockRoot(productId);
        Product variant = productRepository.findByIdForUpdate(variantId)
            .filter(item -> item.getParentProduct() != null && item.getParentProduct().getId().equals(productId))
            .orElseThrow(() -> new ResourceNotFoundException("Variant not found"));
        int previousStock = variant.getStockQuantity();
        BigDecimal previousPrice = variant.getPrice();
        applyVariant(variant, root, request);
        movements.record(variant, previousStock, InventoryMovementReason.ADMIN_ADJUSTMENT, null,
            InventoryMovementService.currentActor());
        productRepository.flush();
        priceHistoryService.recordPriceChange(variant, previousPrice, variant.getPrice());
        priceDropAlertService.notifyPriceDrop(variantId, previousPrice, variant.getPrice());
        if (previousStock == 0 && variant.getStockQuantity() > 0) stockAlertService.notifyBackInStock(variantId);
        return toResponseDTO(variant, ratingSummaries(List.of(root)).get(productId), null);
    }

    private void applyVariant(Product variant, Product root, ProductVariantRequestDTO request) {
        String size = normalizeOptional(request.size());
        String color = normalizeOptional(request.color());
        if (size == null && color == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A size or color is required");
        }
        String sizeKey = size == null ? "" : size.toLowerCase(Locale.ROOT);
        String colorKey = color == null ? "" : color.toLowerCase(Locale.ROOT);
        String key = sizeKey.length() + ":" + sizeKey + colorKey.length() + ":" + colorKey;
        boolean duplicate = variant.getId() == null
            ? productRepository.existsByParentProductIdAndVariantKey(root.getId(), key)
            : productRepository.existsByParentProductIdAndVariantKeyAndIdNot(root.getId(), key, variant.getId());
        if (duplicate) throw new ResponseStatusException(HttpStatus.CONFLICT, "Variant options already exist");
        String sku = request.sku().trim();
        if (variant.getId() == null ? productRepository.existsBySku(sku)
            : productRepository.existsBySkuAndIdNot(sku, variant.getId())) {
            throw new DataIntegrityViolationException("Duplicate SKU: " + sku);
        }
        variant.setSku(sku);
        variant.setName(root.getName());
        variant.setPrice(request.price());
        variant.setStockQuantity(request.stockQuantity());
        variant.setVariantSize(size);
        variant.setVariantColor(color);
        variant.setVariantKey(key);
    }

    private Product lockRoot(Long id) {
        Product product = productRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        if (product.getParentProduct() != null) throw new ResourceNotFoundException("Product not found with id: " + id);
        return product;
    }

    private Product findRoot(Long id) {
        Product product = findProductOrThrow(id);
        if (product.getParentProduct() != null) throw new ResourceNotFoundException("Product not found with id: " + id);
        return product;
    }

    private Product rootProduct(Product product) {
        return product.getParentProduct() == null ? product : product.getParentProduct();
    }

    @Transactional
    public void deleteProduct(Long id) {
        Product existing = findProductOrThrow(id);
        if (existing.getParentProduct() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Variants cannot be deleted independently");
        }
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

    private Map<Long, VariantStats> variantStats(List<Product> products) {
        if (products.isEmpty()) return Map.of();
        return productRepository.summarizeVariants(products.stream().map(Product::getId).toList()).stream()
            .collect(Collectors.toMap(row -> (Long) row[0],
                row -> new VariantStats(((Number) row[1]).longValue(), ((Number) row[2]).longValue())));
    }

    private record VariantStats(long count, long stock) {}

    private ProductResponseDTO toResponseDTO(
        Product product,
        ProductReviewRepository.RatingSummary summary,
        VariantStats stats
    ) {
        Product root = rootProduct(product);
        return new ProductResponseDTO(
            product.getId(),
            product.getSku(),
            root.getName(),
            product.getPrice(),
            product.getStockQuantity(),
            summary == null || summary.getAverageRating() == null ? 0 : summary.getAverageRating(),
            summary == null ? 0 : summary.getReviewCount(),
            root.getDescription(),
            root.getImageUrl(),
            root.getCategory() == null ? null : new CategoryResponseDTO(root.getCategory()),
            product.getParentProduct() == null ? null : root.getId(),
            product.getVariantSize(),
            product.getVariantColor(),
            stats != null && stats.count() > 0,
            product.getStockQuantity() + (stats == null ? 0 : stats.stock())
        );
    }
}