package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.User;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.service.CartService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=${SPRING_DATASOURCE_URL}",
    "spring.datasource.username=${DB_USERNAME}",
    "spring.datasource.password=${DB_PASSWORD}"
})
@EnabledIfSystemProperty(named = "mysql.integration", matches = "true")
class BuyAgainConcurrencyMysqlIntegrationTest {
    @Autowired UserRepository users;
    @Autowired ProductRepository products;
    @Autowired OrderRepository orders;
    @Autowired CartService cart;
    @Autowired TransactionTemplate transactions;
    @Autowired JdbcTemplate jdbc;

    @Test
    void simultaneousSubmissionsOfTheSameReviewDoNotAddTwice() throws Exception {
        Fixture fixture = transactions.execute(status -> {
            User user = new User();
            user.setEmail("buy-race-" + UUID.randomUUID() + "@example.com");
            user.setPasswordHash("unused");
            users.saveAndFlush(user);
            Product product = new Product();
            product.setSku("RACE-" + UUID.randomUUID());
            product.setName("Race product");
            product.setPrice(new BigDecimal("10.00"));
            product.setStockQuantity(10);
            products.saveAndFlush(product);
            Order order = new Order();
            order.setUser(user);
            order.setOrderNumber("ORD-" + UUID.randomUUID());
            order.setIdempotencyKey(UUID.randomUUID().toString());
            OrderItem item = new OrderItem();
            item.setProduct(product);
            item.setSkuSnapshot(product.getSku());
            item.setProductNameSnapshot(product.getName());
            item.setUnitPriceSnapshot(product.getPrice());
            item.setQuantity(2);
            item.setLineTotal(new BigDecimal("20.00"));
            order.addItem(item);
            orders.saveAndFlush(order);
            return new Fixture(user.getId(), user.getEmail(), product.getId(), order.getId(), item.getId());
        });
        var executor = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> add(fixture, ready, start));
            var second = executor.submit(() -> add(fixture, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS) + second.get(15, TimeUnit.SECONDS)).isEqualTo(1);
            Integer quantity = jdbc.queryForObject("select quantity from cart_items where user_id = ? and product_id = ?",
                Integer.class, fixture.userId(), fixture.productId());
            assertThat(quantity).isEqualTo(2);
        } finally {
            start.countDown();
            executor.shutdown();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
            transactions.executeWithoutResult(status -> {
                jdbc.update("delete from cart_items where user_id = ?", fixture.userId());
                jdbc.update("delete from order_items where order_id = ?", fixture.orderId());
                jdbc.update("delete from orders where id = ?", fixture.orderId());
                jdbc.update("delete from users where id = ?", fixture.userId());
                jdbc.update("delete from products where id = ?", fixture.productId());
            });
        }
    }

    private int add(Fixture fixture, CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Race did not start");
        var auth = new UsernamePasswordAuthenticationToken(fixture.email(), null, List.of());
        var request = new CartService.BuyAgainRequest(0L,
            List.of(new CartService.BuyAgainSelection(fixture.itemId(), new BigDecimal("10.00"))));
        try {
            cart.buyAgain(auth, fixture.orderId(), request);
            return 1;
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value() != 409) throw ex;
            return 0;
        }
    }

    private record Fixture(Long userId, String email, Long productId, Long orderId, Long itemId) {}
}
