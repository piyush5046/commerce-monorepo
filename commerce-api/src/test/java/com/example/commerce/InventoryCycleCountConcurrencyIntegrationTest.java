package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.commerce.dto.InventoryCycleCountDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.service.InventoryCycleCountService;
import com.example.commerce.service.InventoryService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:cycle_count_race;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
class InventoryCycleCountConcurrencyIntegrationTest {
    @Autowired ProductRepository products;
    @Autowired UserRepository users;
    @Autowired InventoryMovementRepository movements;
    @Autowired InventoryCycleCountService counts;
    @Autowired InventoryService inventory;

    @Test
    void simultaneousSessionRetriesReturnTheSameSession() throws Exception {
        User user = user();
        long productId = product();
        var request = new InventoryCycleCountDTO.Create(UUID.randomUUID().toString(), List.of(productId));
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> create(user.getEmail(), request, ready, start));
            var second = executor.submit(() -> create(user.getEmail(), request, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void simultaneousApprovalsCannotApplyTheSameCountTwice() throws Exception {
        User user = user();
        long productId = product();
        var count = counts.create(user.getEmail(), new InventoryCycleCountDTO.Create(
            UUID.randomUUID().toString(), List.of(productId)));
        long line = count.lines().getFirst().id();
        counts.start(count.id(), line, 0, user.getEmail());
        counts.count(count.id(), line, 1, BigDecimal.valueOf(3), user.getEmail());
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> approve(count.id(), line, user.getEmail(), ready, start));
            var second = executor.submit(() -> approve(count.id(), line, user.getEmail(), ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(true, false);
            assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(3);
            assertThat(movements.findByProductId(productId, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private long create(String actor, InventoryCycleCountDTO.Create request,
                        CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
        return counts.create(actor, request).id();
    }

    @Test
    void stockAdjustmentAndApprovalCannotBothUseTheSameBaseline() throws Exception {
        User user = user();
        long productId = product();
        var count = counts.create(user.getEmail(), new InventoryCycleCountDTO.Create(
            UUID.randomUUID().toString(), List.of(productId)));
        long line = count.lines().getFirst().id();
        counts.start(count.id(), line, 0, user.getEmail());
        counts.count(count.id(), line, 1, BigDecimal.valueOf(3), user.getEmail());
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var approval = executor.submit(() -> approve(count.id(), line, user.getEmail(), ready, start));
            var adjustment = executor.submit(() -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
                try {
                    inventory.update(productId, 4, 5);
                    return true;
                } catch (ResponseStatusException error) {
                    if (error.getStatusCode().value() != 409) throw error;
                    return false;
                }
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(approval.get(15, TimeUnit.SECONDS), adjustment.get(15, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(true, false);
            assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isIn(3, 5);
            assertThat(movements.findByProductId(productId, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private boolean approve(long countId, long line, String actor, CountDownLatch ready, CountDownLatch start)
        throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
        try {
            counts.apply(countId, line, 2, "Variance", actor);
            return true;
        } catch (ResponseStatusException error) {
            if (error.getStatusCode().value() != 409) throw error;
            return false;
        }
    }

    private User user() {
        User user = new User();
        user.setEmail("cycle-race-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(Role.ADMIN);
        return users.saveAndFlush(user);
    }

    private long product() {
        Product product = new Product();
        product.setSku("CYCLE-RACE-" + UUID.randomUUID());
        product.setName("Race item");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(4);
        return products.saveAndFlush(product).getId();
    }
}
