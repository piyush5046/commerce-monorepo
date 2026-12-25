package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Role;
import com.example.commerce.entity.ShippingAddress;
import com.example.commerce.entity.User;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.ShippingAddressRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.UnpaidOrderExpirationProcessor;
import com.example.commerce.service.InventoryService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:inventory_movement_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
class InventoryMovementIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired ProductRepository products;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired ShippingAddressRepository addresses;
    @Autowired JwtService jwt;
    @Autowired UnpaidOrderExpirationProcessor expiration;
    @Autowired InventoryService inventory;
    @Autowired PlatformTransactionManager transactions;
    User admin;
    User customer;
    String adminToken;
    String customerToken;
    long addressId;

    @BeforeEach
    void setUp() {
        admin = user(Role.ADMIN);
        customer = user(Role.CUSTOMER);
        adminToken = token(admin);
        customerToken = token(customer);
        ShippingAddress address = new ShippingAddress();
        address.setUser(customer);
        address.setLabel("Home");
        address.setRecipientName("Customer");
        address.setPhone("555-0100");
        address.setAddressLine1("123 Main");
        address.setCity("Town");
        address.setRegion("CA");
        address.setPostalCode("90210");
        address.setCountry("US");
        addressId = addresses.saveAndFlush(address).getId();
    }

    @Test
    void recordsProductAndVariantAdjustmentsAndPreservesHistoryAfterDeletion() throws Exception {
        long productId = createProduct(4);
        String rootSku = products.findById(productId).orElseThrow().getSku();
        mockMvc.perform(put("/api/products/{id}", productId).header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"sku":"%s","name":"Renamed product","price":10,"stockQuantity":8}
                    """.formatted(rootSku)))
            .andExpect(status().isOk());
        String sku = "VAR-" + UUID.randomUUID();
        String response = mockMvc.perform(post("/api/products/{id}/variants", productId)
                .header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"sku":"%s","size":"M","color":"Blue","price":12,"stockQuantity":3}
                    """.formatted(sku)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long variantId = mapper.readTree(response).get("id").asLong();
        mockMvc.perform(put("/api/products/{id}/variants/{variantId}", productId, variantId)
                .header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"sku":"%s","size":"M","color":"Blue","price":12,"stockQuantity":6}
                    """.formatted(sku)))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/admin/inventory/{id}", variantId)
                .header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedStock\":6,\"stockQuantity\":2}"))
            .andExpect(status().isOk());
        mockMvc.perform(put("/api/admin/inventory/{id}", variantId)
                .header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedStock\":6,\"stockQuantity\":8}"))
            .andExpect(status().isConflict());
        mockMvc.perform(put("/api/admin/inventory/{id}", variantId)
                .header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedStock\":2,\"stockQuantity\":2}"))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/inventory/movements"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", customerToken))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/inventory/history")).andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", adminToken)
                .param("productId", "0"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", adminToken)
                .param("productId", variantId + "").param("size", "1").param("page", "0"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.items[0].reason").value("ADMIN_ADJUSTMENT"))
            .andExpect(jsonPath("$.items[0].previousStock").value(6))
            .andExpect(jsonPath("$.items[0].newStock").value(2))
            .andExpect(jsonPath("$.items[0].change").value(-4))
            .andExpect(jsonPath("$.items[0].actor").value(admin.getEmail()))
            .andExpect(jsonPath("$.items[0].createdAt").isNotEmpty());
        mockMvc.perform(delete("/api/products/{id}", productId).header("Authorization", adminToken))
            .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", adminToken)
                .param("productId", variantId + ""))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.items[2].sku").value(sku))
            .andExpect(jsonPath("$.items[2].productName").value("Renamed product"))
            .andExpect(jsonPath("$.items[2].reason").value("INITIAL_STOCK"));
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", adminToken)
                .param("productId", productId + ""))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.items[0].reason").value("ADMIN_ADJUSTMENT"))
            .andExpect(jsonPath("$.items[0].previousStock").value(4))
            .andExpect(jsonPath("$.items[0].newStock").value(8))
            .andExpect(jsonPath("$.items[0].actor").value(admin.getEmail()));
    }

    @Test
    void recordsReservationCancellationIdempotencyAndFailedOrderRollback() throws Exception {
        long first = createProduct(5);
        long second = createProduct(1);
        String failed = orderBody(first, 2, second, 2);
        mockMvc.perform(post("/api/orders").header("Authorization", customerToken)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(failed))
            .andExpect(status().isConflict());
        assertThat(products.findById(first).orElseThrow().getStockQuantity()).isEqualTo(5);
        assertThat(products.findById(second).orElseThrow().getStockQuantity()).isEqualTo(1);
        history(first, 1);
        history(second, 1);

        String key = UUID.randomUUID().toString();
        String body = orderBody(first, 2);
        String response = mockMvc.perform(post("/api/orders").header("Authorization", customerToken)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = mapper.readTree(response).get("id").asLong();
        mockMvc.perform(post("/api/orders").header("Authorization", customerToken)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated());
        mockMvc.perform(post("/api/orders/{id}/cancel", orderId).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/orders/{id}/cancel", orderId).header("Authorization", customerToken))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", adminToken)
                .param("productId", first + ""))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.items[0].reason").value("ORDER_CANCELLED"))
            .andExpect(jsonPath("$.items[0].previousStock").value(3))
            .andExpect(jsonPath("$.items[0].newStock").value(5))
            .andExpect(jsonPath("$.items[0].actor").value(customer.getEmail()))
            .andExpect(jsonPath("$.items[0].orderId").value(orderId))
            .andExpect(jsonPath("$.items[1].reason").value("ORDER_PLACED"))
            .andExpect(jsonPath("$.items[1].previousStock").value(5))
            .andExpect(jsonPath("$.items[1].newStock").value(3))
            .andExpect(jsonPath("$.items[1].actor").value(customer.getEmail()));
    }

    @Test
    void labelsAutomaticExpirationAsSystem() throws Exception {
        long product = createProduct(2);
        String response = mockMvc.perform(post("/api/orders").header("Authorization", customerToken)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(orderBody(product, 1)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = mapper.readTree(response).get("id").asLong();
        assertThat(expiration.expireIfOverdue(orderId, Instant.now().plus(2, ChronoUnit.DAYS))).isTrue();
        assertThat(expiration.expireIfOverdue(orderId, Instant.now().plus(2, ChronoUnit.DAYS))).isFalse();
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", adminToken)
                .param("productId", product + ""))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.items[0].reason").value("ORDER_CANCELLED"))
            .andExpect(jsonPath("$.items[0].actor").isEmpty())
            .andExpect(jsonPath("$.items[0].orderId").value(orderId));
    }

    @Test
    void recordsEachSkuInAMultiItemOrder() throws Exception {
        long first = createProduct(4);
        long second = createProduct(6);
        String response = mockMvc.perform(post("/api/orders").header("Authorization", customerToken)
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                .content(orderBody(first, 1, second, 2)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = mapper.readTree(response).get("id").asLong();
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", adminToken)
                .param("productId", first + ""))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.items[0].orderId").value(orderId))
            .andExpect(jsonPath("$.items[0].previousStock").value(4))
            .andExpect(jsonPath("$.items[0].newStock").value(3));
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", adminToken)
                .param("productId", second + ""))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.items[0].orderId").value(orderId))
            .andExpect(jsonPath("$.items[0].previousStock").value(6))
            .andExpect(jsonPath("$.items[0].newStock").value(4));
        mockMvc.perform(post("/api/orders/{id}/cancel", orderId).header("Authorization", customerToken))
            .andExpect(status().isOk());
        assertThat(products.findById(first).orElseThrow().getStockQuantity()).isEqualTo(4);
        assertThat(products.findById(second).orElseThrow().getStockQuantity()).isEqualTo(6);
        history(first, 3);
        history(second, 3);
    }

    @Test
    void rollsBackMovementWhenTheStockTransactionFails() throws Exception {
        long product = createProduct(2);
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            inventory.update(product, 2, 8);
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(products.findById(product).orElseThrow().getStockQuantity()).isEqualTo(2);
        history(product, 1);
    }

    @Test
    void rollsBackTheLowStockAlertWithTheInventoryChange() throws Exception {
        long product = createProduct(5);
        inventory.updateReorderPoint(product, null, 3);
        String key = "low-stock:" + product + ":1:" + admin.getId();
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            inventory.update(product, 5, 2);
            assertThat(outbox.findByEventKey(key)).isPresent();
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        var saved = products.findById(product).orElseThrow();
        assertThat(saved.getStockQuantity()).isEqualTo(5);
        assertThat(saved.getLowStockAlertGeneration()).isZero();
        assertThat(outbox.findByEventKey(key)).isEmpty();
        history(product, 1);
    }

    private long createProduct(int stock) throws Exception {
        String response = mockMvc.perform(post("/api/products").header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"sku":"SKU-%s","name":"Movement product","price":10,"stockQuantity":%d}
                    """.formatted(UUID.randomUUID(), stock)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return mapper.readTree(response).get("id").asLong();
    }

    private String orderBody(long first, int quantity, long... other) {
        String items = "{\"productId\":" + first + ",\"quantity\":" + quantity + "}";
        if (other.length != 0) items += ",{\"productId\":" + other[0] + ",\"quantity\":" + other[1] + "}";
        return "{\"shippingAddressId\":" + addressId + ",\"items\":[" + items + "]}";
    }

    private void history(long productId, int count) throws Exception {
        mockMvc.perform(get("/api/admin/inventory/movements").header("Authorization", adminToken)
                .param("productId", productId + ""))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(count));
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("movement-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String token(User user) { return "Bearer " + jwt.generateToken(user); }
}
