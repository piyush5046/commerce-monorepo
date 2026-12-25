package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.service.InventoryService;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=${SPRING_DATASOURCE_URL}",
    "spring.datasource.username=${DB_USERNAME}",
    "spring.datasource.password=${DB_PASSWORD}"
})
@EnabledIfSystemProperty(named = "mysql.integration", matches = "true")
class LowStockAlertConcurrencyMysqlIntegrationTest {
    @Autowired ProductRepository products;
    @Autowired UserRepository users;
    @Autowired InventoryMovementRepository movements;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired InventoryService inventory;

    @Test
    void competingStockUpdatesCreateOnlyOneAlertEpisode() throws Exception {
        User admin = new User();
        admin.setEmail("low-stock-race-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("unused");
        admin.setRole(Role.ADMIN);
        admin = users.saveAndFlush(admin);
        Product product = new Product();
        product.setSku("LOW-RACE-" + UUID.randomUUID());
        product.setName("Race product");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(5);
        long productId = products.saveAndFlush(product).getId();
        String prefix = "low-stock:" + productId + ":";
        long adminId = admin.getId();
        var executor = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try {
            inventory.updateReorderPoint(productId, null, 3);
            var first = executor.submit(() -> update(productId, ready, start));
            var second = executor.submit(() -> update(productId, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS) + second.get(15, TimeUnit.SECONDS)).isEqualTo(1);
            assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(3);
            assertThat(products.findById(productId).orElseThrow().getLowStockAlertGeneration()).isEqualTo(1);
            assertThat(outbox.findByEventKey(prefix + "1:" + adminId)).isPresent();
            assertThat(outbox.findByEventKey(prefix + "2:" + adminId)).isEmpty();
        } finally {
            start.countDown();
            executor.shutdown();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
            outbox.deleteAll(outbox.findAll().stream()
                .filter(entry -> entry.getEventKey().startsWith(prefix)).toList());
            movements.deleteAll(movements.findByProductId(productId, PageRequest.of(0, 100)).getContent());
            products.deleteById(productId);
            users.deleteById(adminId);
        }
    }

    private int update(long productId, CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
        try {
            inventory.update(productId, 5, 3);
            return 1;
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value() != 409) throw ex;
            return 0;
        }
    }
}
