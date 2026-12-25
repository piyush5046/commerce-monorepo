package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.StockAlertSubscription;
import com.example.commerce.entity.User;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:purchase_order_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
class PurchaseOrderIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired ProductRepository productRepository;
    @Autowired ProductService products;
    @Autowired StockAlertSubscriptionRepository subscriptions;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired InventoryMovementRepository movements;
    @Autowired JwtService jwt;
    User admin;
    User customer;

    @BeforeEach
    void setUp() {
        admin = user(Role.ADMIN);
        customer = user(Role.CUSTOMER);
    }

    @Test
    void createsAndReceivesVariantWithIdempotencyHistoryAndAlerts() throws Exception {
        long root = product(0);
        long variant = products.createVariant(root, new ProductVariantRequestDTO(
            "PO-V-" + UUID.randomUUID(), "M", "Blue", BigDecimal.TEN, 0)).id();
        StockAlertSubscription subscription = new StockAlertSubscription();
        subscription.setProduct(productRepository.findById(variant).orElseThrow());
        subscription.setUser(customer);
        long subscriptionId = subscriptions.saveAndFlush(subscription).getId();
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", variant).header("Authorization", token(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedReorderPoint\":null,\"reorderPoint\":2}"))
            .andExpect(status().isOk());

        JsonNode order = create(root, 2, variant, 4);
        long id = order.get("id").asLong();
        long rootLine = order.get("lines").get(0).get("id").asLong();
        long variantLine = order.get("lines").get(1).get("id").asLong();
        assertThat(order.get("supplier").asString()).isEqualTo("Example supplier");
        assertThat(order.get("lines").get(1).get("color").asString()).isEqualTo("Blue");
        String key = UUID.randomUUID().toString();
        String request = receipt(variantLine, key, 0, 3);
        String response = receive(id, request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        receive(id, request).andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(mapper.readTree(response).get("id").asLong()));
        receive(id, receipt(variantLine, key, 0, 2)).andExpect(status().isConflict());
        receive(id, receipt(variantLine, UUID.randomUUID().toString(), 0, 1)).andExpect(status().isConflict());
        receive(id, receipt(variantLine, UUID.randomUUID().toString(), 3, 2)).andExpect(status().isConflict());

        assertThat(productRepository.findById(variant).orElseThrow().getStockQuantity()).isEqualTo(3);
        var records = movements.findByProductId(variant, PageRequest.of(0, 20)).getContent().stream()
            .filter(m -> m.getReason() == InventoryMovementReason.PURCHASE_RECEIVED).toList();
        assertThat(records).hasSize(1);
        assertThat(records.getFirst().getPurchaseOrderId()).isEqualTo(id);
        assertThat(outbox.findByEventKey("stock-alert:" + subscriptionId + ":1")).isPresent();
        mvc.perform(get("/api/admin/purchase-orders/{id}", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PARTIALLY_RECEIVED"));
        mvc.perform(get("/api/admin/purchase-orders/{id}/receipts", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].receivedBy").value(admin.getEmail()));

        receive(id, receipt(variantLine, UUID.randomUUID().toString(), 3, 1)).andExpect(status().isOk());
        receive(id, receipt(rootLine, UUID.randomUUID().toString(), 0, 2)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/purchase-orders/{id}", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RECEIVED"));
        mvc.perform(post("/api/admin/purchase-orders/{id}/cancel", id).header("Authorization", token(admin)))
            .andExpect(status().isConflict());
        mvc.perform(put("/api/admin/inventory/{id}", variant).header("Authorization", token(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":4,\"stockQuantity\":2}"))
            .andExpect(status().isOk());
        assertThat(outbox.findByEventKey("low-stock:" + variant + ":2:" + admin.getId())).isPresent();
    }

    @Test
    void enforcesAuthorizationValidationAndCancellation() throws Exception {
        long product = product(0);
        for (String endpoint : new String[]{"/api/admin/inventory", "/api/admin/purchase-orders"}) {
            mvc.perform(options(endpoint).header("Origin", "http://localhost:4200")
                    .header("Access-Control-Request-Method", "GET")
                    .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
        }
        mvc.perform(options("/api/admin/purchase-orders/1/receipts")
                .header("Origin", "http://localhost:4200")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
        mvc.perform(get("/api/admin/purchase-orders")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/purchase-orders").header("Authorization", token(customer)))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/purchase-orders").header("Authorization", token(customer))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        createRequest("{\"supplier\":\" \",\"lines\":[]}").andExpect(status().isBadRequest());
        createRequest("{\"supplier\":\"S\",\"lines\":[{\"productId\":" + product
            + ",\"quantity\":1.5}]}").andExpect(status().isBadRequest());
        createRequest("{\"supplier\":\"S\",\"lines\":[{\"productId\":" + product + ",\"quantity\":1},"
            + "{\"productId\":" + product + ",\"quantity\":2}]}").andExpect(status().isBadRequest());
        JsonNode order = create(product, 2);
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        receive(id, receipt(line, "invalid", 0, 1)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/purchase-orders/{id}/cancel", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.cancelledBy").value(admin.getEmail()));
        receive(id, receipt(line, UUID.randomUUID().toString(), 0, 1)).andExpect(status().isConflict());
        assertThat(productRepository.findById(product).orElseThrow().getStockQuantity()).isZero();
        mvc.perform(get("/api/admin/purchase-orders").header("Authorization", token(admin)).param("size", "101"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void refusesOverflowAndDeletedSkusWithoutRecordingReceipts() throws Exception {
        long full = product(Integer.MAX_VALUE);
        long deleted = product(0);
        JsonNode order = create(full, 1, deleted, 1);
        long id = order.get("id").asLong();
        long fullLine = order.get("lines").get(0).get("id").asLong();
        long deletedLine = order.get("lines").get(1).get("id").asLong();
        productRepository.deleteById(deleted);
        receive(id, receipt(fullLine, UUID.randomUUID().toString(), 0, 1)).andExpect(status().isConflict());
        receive(id, receipt(deletedLine, UUID.randomUUID().toString(), 0, 1)).andExpect(status().isConflict());
        mvc.perform(get("/api/admin/purchase-orders/{id}/receipts", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/admin/purchase-orders/{id}", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void cancellingAPartiallyReceivedOrderPreservesItsStockAndReceipts() throws Exception {
        long product = product(0);
        JsonNode order = create(product, 4);
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        String request = receipt(line, UUID.randomUUID().toString(), 0, 2);
        receive(id, request).andExpect(status().isOk());
        mvc.perform(post("/api/admin/purchase-orders/{id}/cancel", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.lines[0].receivedQuantity").value(2));
        receive(id, request).andExpect(status().isOk());
        receive(id, receipt(line, UUID.randomUUID().toString(), 2, 1)).andExpect(status().isConflict());
        assertThat(productRepository.findById(product).orElseThrow().getStockQuantity()).isEqualTo(2);
        mvc.perform(get("/api/admin/purchase-orders/{id}/receipts", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
    }

    private JsonNode create(long product, int quantity) throws Exception {
        return create(product, quantity, null, 0);
    }

    private JsonNode create(long product, int quantity, Long other, int otherQuantity) throws Exception {
        String lines = "{\"productId\":" + product + ",\"quantity\":" + quantity + "}"
            + (other == null ? "" : ",{\"productId\":" + other + ",\"quantity\":" + otherQuantity + "}");
        return mapper.readTree(createRequest("{\"supplier\":\" Example supplier \",\"lines\":[" + lines + "]}")
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private org.springframework.test.web.servlet.ResultActions createRequest(String body) throws Exception {
        return mvc.perform(post("/api/admin/purchase-orders").header("Authorization", token(admin))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private org.springframework.test.web.servlet.ResultActions receive(long id, String body) throws Exception {
        return mvc.perform(post("/api/admin/purchase-orders/{id}/receipts", id)
            .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String receipt(long line, String key, int expected, int quantity) {
        return "{\"lineId\":" + line + ",\"requestKey\":\"" + key + "\",\"expectedReceived\":"
            + expected + ",\"quantity\":" + quantity + "}";
    }

    private long product(int stock) {
        return products.createProduct(new ProductRequestDTO("PO-" + UUID.randomUUID(),
            "Purchase product", BigDecimal.TEN, stock)).id();
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("purchase-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String token(User user) { return "Bearer " + jwt.generateToken(user); }
}
