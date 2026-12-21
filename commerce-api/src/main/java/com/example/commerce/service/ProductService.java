package com.example.commerce.service;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.ProductReviewStatus;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.ProductReviewRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductReviewRepository reviewRepository;
    private final StockAlertService stockAlertService;

    public ProductService(
        ProductRepository productRepository,
        ProductReviewRepository reviewRepository,
        StockAlertService stockAlertService
    ) {
        this.productRepository = productRepository;
        this.reviewRepository = reviewRepository;
        this.stockAlertService = stockAlertService;
    }

    public List<ProductResponseDTO> getAllProducts() {
        List<Product> products = productRepository.findAll();
        Map<Long, ProductReviewRepository.RatingSummary> summaries = ratingSummaries(products);
        return products.stream()
            .map(product -> toResponseDTO(product, summaries.get(product.getId())))
            .toList();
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
            summary == null ? 0 : summary.getReviewCount()
        );
    }
}