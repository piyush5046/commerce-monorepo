package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@EnabledIfSystemProperty(named = "mysql.integration", matches = "true")
class ProductMysqlIntegrationTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Test
    void shouldPersistAndFetchProductInMysql() {
        String sku = "IT-SKU-" + System.nanoTime();
        ProductResponseDTO created = productService.createProduct(
            new ProductRequestDTO(sku, "Integration Test Mouse", new BigDecimal("29.99"), 5)
        );

        ProductResponseDTO fetched = productService.getProductById(created.id());

        assertThat(fetched.sku()).isEqualTo(sku);
        assertThat(fetched.stockQuantity()).isEqualTo(5);
        assertThat(productRepository.existsById(created.id())).isTrue();
    }
}