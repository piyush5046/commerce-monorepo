package com.example.commerce.service;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.ProductRepository;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public List<ProductResponseDTO> getAllProducts() {
        return productRepository.findAll().stream()
            .map(this::toResponseDTO)
            .toList();
    }

    public ProductResponseDTO getProductById(Long id) {
        return toResponseDTO(findProductOrThrow(id));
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
        return toResponseDTO(saved);
    }

    @Transactional
    public ProductResponseDTO updateProduct(Long id, ProductRequestDTO request) {
        Product existing = findProductOrThrow(id);
        String normalizedSku = request.sku().trim();

        if (productRepository.existsBySkuAndIdNot(normalizedSku, id)) {
            throw new DataIntegrityViolationException("Duplicate SKU: " + normalizedSku);
        }

        existing.setSku(normalizedSku);
        existing.setName(request.name().trim());
        existing.setPrice(request.price());
        existing.setStockQuantity(request.stockQuantity());

        return toResponseDTO(existing);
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

    private ProductResponseDTO toResponseDTO(Product product) {
        return new ProductResponseDTO(
            product.getId(),
            product.getSku(),
            product.getName(),
            product.getPrice(),
            product.getStockQuantity()
        );
    }
}