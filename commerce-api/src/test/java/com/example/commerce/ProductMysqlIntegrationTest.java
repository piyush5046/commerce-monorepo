package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.service.InventoryService;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@Transactional
@EnabledIfSystemProperty(named = "mysql.integration", matches = "true")
class ProductMysqlIntegrationTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private InventoryService inventory;

    @Autowired
    private InventoryMovementRepository movements;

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

    @Test
    void managesDefaultAndVariantInventoryInMysql() {
        String prefix = "INV-" + System.nanoTime();
        var root = productService.createProduct(new ProductRequestDTO(prefix, "MySQL Chair", new BigDecimal("10.00"), 0));
        var variant = productService.createVariant(root.id(),
            new ProductVariantRequestDTO(prefix + "-BLUE", "M", "Blue", new BigDecimal("12.00"), 3));
        var page = inventory.list("low_stock", 3, prefix,
            PageRequest.of(0, 20, Sort.by("stockQuantity").and(Sort.by("id"))));
        assertThat(page.getContent()).extracting("id").containsExactly(variant.id());
        assertThat(inventory.update(root.id(), 0, 2).stockQuantity()).isEqualTo(2);
        assertThat(inventory.update(variant.id(), 3, 5).stockQuantity()).isEqualTo(5);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentVariantUpdatesRejectOneStaleQuantity() throws Exception {
        String prefix = "CONCURRENT-" + System.nanoTime();
        var root = productService.createProduct(new ProductRequestDTO(prefix, "Concurrent", BigDecimal.TEN, 0));
        try {
            var variant = productService.createVariant(root.id(),
                new ProductVariantRequestDTO(prefix + "-BLUE", "M", "Blue", BigDecimal.TEN, 4));
            var start = new CountDownLatch(1);
            try (var executor = Executors.newFixedThreadPool(2)) {
                var first = executor.submit(() -> updateAfter(start, variant.id(), 5));
                var second = executor.submit(() -> updateAfter(start, variant.id(), 6));
                start.countDown();
                assertThat(java.util.List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
            }
            assertThat(productService.getProductById(variant.id()).stockQuantity()).isIn(5, 6);
            var history = movements.findByProductId(variant.id(), PageRequest.of(0, 10, Sort.by("id"))).getContent();
            assertThat(history).hasSize(2);
            assertThat(history.get(1).getReason()).isEqualTo(InventoryMovementReason.ADMIN_ADJUSTMENT);
            assertThat(history.get(1).getPreviousStock()).isEqualTo(4);
            assertThat(history.get(1).getNewStock()).isEqualTo(productService.getProductById(variant.id()).stockQuantity());
        } finally {
            productService.deleteProduct(root.id());
        }
    }

    private int updateAfter(CountDownLatch start, Long id, int quantity) throws InterruptedException {
        start.await();
        try {
            inventory.update(id, 4, quantity);
            return 200;
        } catch (ResponseStatusException error) {
            return error.getStatusCode().value();
        }
    }
}