package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import com.example.commerce.dto.PurchaseOrderDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.service.InventoryService;
import com.example.commerce.service.PurchaseOrderService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:inventory_planning_race;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@Import(InventoryPlanningConcurrencyIntegrationTest.SnapshotConfig.class)
class InventoryPlanningConcurrencyIntegrationTest {
    @Autowired ProductRepository products;
    @Autowired PurchaseOrderService purchaseOrderService;
    @Autowired InventoryService inventory;
    private static volatile CountDownLatch ready;
    private static volatile CountDownLatch resume;

    @AfterEach
    void clearAuthentication() {
        ready = null;
        resume = null;
        SecurityContextHolder.clearContext();
    }

    @TestConfiguration
    static class SnapshotConfig {
        @Bean
        HibernatePropertiesCustomizer pauseOutstandingQuery() {
            StatementInspector inspector = sql -> {
                CountDownLatch waiting = ready;
                CountDownLatch release = resume;
                if (waiting != null && release != null && sql.contains("purchase_order_lines") && sql.contains("sum(")) {
                    waiting.countDown();
                    try {
                        if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Receipt did not complete");
                    } catch (InterruptedException error) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Snapshot test interrupted", error);
                    }
                }
                return sql;
            };
            return properties -> properties.put("hibernate.session_factory.statement_inspector", inspector);
        }
    }

    @Test
    void stockAndIncomingUseTheSameSnapshotDuringAReceipt() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
            new TestingAuthenticationToken("planning-admin@example.com", null, "ROLE_ADMIN"));
        Product product = new Product();
        product.setSku("PLAN-RACE-" + UUID.randomUUID());
        product.setName("Planning race");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(2);
        product.setReplenishmentTarget(10);
        product = products.saveAndFlush(product);
        var order = purchaseOrderService.create(new PurchaseOrderDTO.CreateRequest("Supplier",
            List.of(new PurchaseOrderDTO.CreateLine(product.getId(), BigDecimal.valueOf(4))), null));
        ready = new CountDownLatch(1);
        resume = new CountDownLatch(1);
        var executor = Executors.newSingleThreadExecutor();
        try {
            String sku = product.getSku();
            var before = executor.submit(() -> inventory.list("all", 5, sku, PageRequest.of(0, 20)).getContent().getFirst());
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            purchaseOrderService.receive(order.id(), new PurchaseOrderDTO.ReceiveRequest(order.lines().getFirst().id(),
                UUID.randomUUID().toString(), BigDecimal.ZERO, BigDecimal.valueOf(2)));
            resume.countDown();
            var snapshot = before.get(15, TimeUnit.SECONDS);
            assertThat(snapshot.stockQuantity()).isEqualTo(4);
            assertThat(snapshot.incomingQuantity()).isEqualTo("2");
            assertThat(snapshot.suggestedOrderQuantity()).isEqualTo(4);
            var after = inventory.list("all", 5, sku, PageRequest.of(0, 20)).getContent().getFirst();
            assertThat(after.stockQuantity()).isEqualTo(4);
            assertThat(after.incomingQuantity()).isEqualTo("2");
            assertThat(after.suggestedOrderQuantity()).isEqualTo(4);
        } finally {
            resume.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }
}
