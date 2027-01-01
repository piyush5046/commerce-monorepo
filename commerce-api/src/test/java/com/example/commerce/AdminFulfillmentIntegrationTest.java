package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "app.payment.provider=mock",
    "spring.datasource.url=jdbc:h2:mem:fulfillment_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class AdminFulfillmentIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired OrderRepository orders;
    @Autowired ProductRepository products;
    @Autowired PaymentRepository payments;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired EntityManager entityManager;

    String admin;
    String customerToken;
    User customer;
    Product product;

    @BeforeEach
    void setUp() {
        customer = user(Role.CUSTOMER);
        customerToken = token(customer);
        admin = token(user(Role.ADMIN));
        product = new Product();
        product.setSku("PICK-" + UUID.randomUUID());
        product.setName("Original product");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(7);
        product = products.saveAndFlush(product);
    }

    @Test
    void queueIsAdminOnlyAndUsesLatestSuccessfulPaymentWithStablePagination() throws Exception {
        Order first = order(OrderStatus.CONFIRMED);
        payment(first, PaymentStatus.FAILED);
        payment(first, PaymentStatus.SUCCEEDED);
        Order second = order(OrderStatus.CONFIRMED);
        payment(second, PaymentStatus.SUCCEEDED);
        Order superseded = order(OrderStatus.CONFIRMED);
        payment(superseded, PaymentStatus.SUCCEEDED);
        payment(superseded, PaymentStatus.FAILED);
        order(OrderStatus.CONFIRMED);
        Order shipped = order(OrderStatus.SHIPPED);
        payment(shipped, PaymentStatus.SUCCEEDED);
        Order cancelled = order(OrderStatus.CANCELLED);
        payment(cancelled, PaymentStatus.SUCCEEDED);
        Order refundPending = order(OrderStatus.CONFIRMED);
        payment(refundPending, PaymentStatus.REFUND_PENDING);

        mockMvc.perform(get("/api/admin/orders/fulfillment")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/fulfillment"))
            .andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        mockMvc.perform(get("/api/admin/orders/fulfillment").header("Authorization", customerToken))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/orders/fulfillment").header("Authorization", admin).param("size", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.orders[0].id").value(first.getId()))
            .andExpect(jsonPath("$.orders[0].items[0].sku").value("SNAPSHOT-SKU"))
            .andExpect(jsonPath("$.orders[0].items[0].variantSize").value("L"))
            .andExpect(jsonPath("$.orders[0].items[0].variantColor").value("Blue"))
            .andExpect(jsonPath("$.orders[0].items[0].quantity").value(2))
            .andExpect(jsonPath("$.orders[0].items[0].packed").value(false));
        mockMvc.perform(get("/api/admin/orders/fulfillment").header("Authorization", admin)
                .param("page", "1").param("size", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.orders[0].id").value(second.getId()));
        mockMvc.perform(get("/api/admin/orders/fulfillment").header("Authorization", admin).param("size", "101"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/orders/fulfillment").header("Authorization", admin)
                .param("page", "2147483647"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/orders/fulfillment/{id}/items/{item}",
                refundPending.getId(), refundPending.getItems().getFirst().getId())
                .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedPacked\":false,\"packed\":true}"))
            .andExpect(status().isConflict());
    }

    @Test
    void checklistPersistsRejectsStaleAndForeignItemsAndDoesNotChangeShippingOrStock() throws Exception {
        Order order = order(OrderStatus.CONFIRMED);
        payment(order, PaymentStatus.SUCCEEDED);
        Order other = order(OrderStatus.CONFIRMED);
        payment(other, PaymentStatus.SUCCEEDED);
        long id = order.getId();
        long itemId = order.getItems().getFirst().getId();
        long otherItem = other.getItems().getFirst().getId();
        String check = "{\"expectedPacked\":false,\"packed\":true}";

        mockMvc.perform(put("/api/admin/orders/fulfillment/{id}/items/{item}", id, itemId)
                .header("Authorization", customerToken).contentType(MediaType.APPLICATION_JSON).content(check))
            .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/orders/fulfillment/{id}/items/{item}", id, otherItem)
                .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(check))
            .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/admin/orders/fulfillment/{id}/items/{item}", id, itemId)
                .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content("{\"packed\":true}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/orders/fulfillment/{id}/items/{item}", id, itemId)
                .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(check))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].packed").value(true));
        entityManager.flush();
        entityManager.clear();
        mockMvc.perform(get("/api/admin/orders/fulfillment").header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.orders[0].items[0].packed").value(true));
        mockMvc.perform(put("/api/admin/orders/fulfillment/{id}/items/{item}", id, itemId)
                .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(check))
            .andExpect(status().isConflict());
        mockMvc.perform(put("/api/admin/orders/fulfillment/{id}/items/{item}", id, itemId)
                .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedPacked\":true,\"packed\":false}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].packed").value(false));

        mockMvc.perform(patch("/api/orders/{id}/status", id).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SHIPPED\",\"carrier\":\"UPS\",\"trackingNumber\":\"123\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SHIPPED"));
        mockMvc.perform(put("/api/admin/orders/fulfillment/{id}/items/{item}", id, itemId)
                .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(check))
            .andExpect(status().isConflict());
        mockMvc.perform(get("/api/admin/orders/fulfillment").header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.orders[0].id").value(other.getId()));
        assertThat(products.findById(product.getId()).orElseThrow().getStockQuantity()).isEqualTo(7);
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("fulfillment-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String token(User user) {
        return "Bearer " + jwt.generateToken(user);
    }

    private Order order(OrderStatus status) {
        Order order = new Order();
        order.setUser(customer);
        order.setOrderNumber("ORD-" + UUID.randomUUID());
        order.setIdempotencyKey(UUID.randomUUID().toString());
        order.setStatus(status);
        order.setCurrency("USD");
        order.setTotalAmount(new BigDecimal("20.00"));
        ReflectionTestUtils.setField(order, "createdAt", Instant.parse("2026-01-01T00:00:00Z"));
        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setSkuSnapshot("SNAPSHOT-SKU");
        item.setProductNameSnapshot("Snapshot name");
        item.setVariantSizeSnapshot("L");
        item.setVariantColorSnapshot("Blue");
        item.setQuantity(2);
        item.setUnitPriceSnapshot(BigDecimal.TEN);
        item.setLineTotal(new BigDecimal("20.00"));
        order.addItem(item);
        return orders.saveAndFlush(order);
    }

    private void payment(Order order, PaymentStatus status) {
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(new BigDecimal("20.00"));
        payment.setPaymentMethod("MOCK_SUCCESS");
        payment.setProviderReference(UUID.randomUUID().toString());
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        payment.setStatus(status);
        ReflectionTestUtils.setField(payment, "createdAt", Instant.parse("2026-01-02T00:00:00Z"));
        payments.saveAndFlush(payment);
    }
}
