package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.InventoryItemDTO;
import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:inventory_planning_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
class InventoryPlanningIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired ProductService products;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired JwtService jwt;
    User admin;
    User customer;
    String prefix;

    @BeforeEach
    void setUp() {
        admin = user(Role.ADMIN);
        customer = user(Role.CUSTOMER);
        prefix = "PLAN-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void tracksOutstandingOrdersAndSuggestionsAcrossReceiptsAndCancellations() throws Exception {
        long root = product("ROOT", 2);
        long variant = products.createVariant(root, new ProductVariantRequestDTO(
            prefix + "-BLUE", "M", "Blue", BigDecimal.TEN, 0)).id();
        target(root, null, 10).andExpect(status().isOk()).andExpect(jsonPath("$.incomingQuantity").value("0"))
            .andExpect(jsonPath("$.suggestedOrderQuantity").value(8));
        target(variant, null, 5).andExpect(status().isOk());
        point(root, 2);
        point(variant, 0);

        JsonNode first = order(root, 4, variant, 3);
        JsonNode second = order(root, 3, null, 0);
        JsonNode third = order(variant, 2, null, 0);
        assertItem(prefix + "-ROOT", "7", 1, 2);
        assertItem(prefix + "-BLUE", "5", 0, 0);
        target(root, 10, 9).andExpect(status().isOk())
            .andExpect(jsonPath("$.incomingQuantity").value("7"))
            .andExpect(jsonPath("$.suggestedOrderQuantity").value(0));
        target(root, 9, 10).andExpect(status().isOk());
        mvc.perform(put("/api/admin/inventory/{id}", root).header("Authorization", token(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":2,\"stockQuantity\":2}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.incomingQuantity").value("7"))
            .andExpect(jsonPath("$.suggestedOrderQuantity").value(1));
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", root).header("Authorization", token(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedReorderPoint\":2,\"reorderPoint\":2}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.incomingQuantity").value("7"))
            .andExpect(jsonPath("$.suggestedOrderQuantity").value(1));
        mvc.perform(get("/api/admin/inventory").header("Authorization", token(admin))
                .param("status", "reorder").param("q", prefix).param("size", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.items[0].sku").value(prefix + "-BLUE"));
        assertThat(outbox.findByEventKey("low-stock:" + root + ":2:" + admin.getId())).isEmpty();

        long firstId = first.get("id").asLong();
        long rootLine = first.get("lines").get(0).get("id").asLong();
        long variantLine = first.get("lines").get(1).get("id").asLong();
        String rootReceipt = receipt(rootLine, 0, 2);
        receive(firstId, rootReceipt);
        receive(firstId, rootReceipt);
        receive(firstId, receipt(variantLine, 0, 1));
        assertItem(prefix + "-ROOT", "5", 1, 4);
        assertItem(prefix + "-BLUE", "4", 0, 1);
        cancel(second.get("id").asLong());
        assertItem(prefix + "-ROOT", "2", 4, 4);
        receive(firstId, receipt(rootLine, 2, 2));
        receive(firstId, receipt(variantLine, 1, 2));
        assertItem(prefix + "-ROOT", "0", 4, 6);
        assertItem(prefix + "-BLUE", "2", 0, 3);
        cancel(third.get("id").asLong());
        assertItem(prefix + "-BLUE", "0", 2, 3);
        mvc.perform(get("/api/admin/inventory").header("Authorization", token(admin))
                .param("status", "reorder").param("q", prefix))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void validatesTargetsAndKeepsThemIndependentOfReorderPoints() throws Exception {
        long id = product("VALID", 1);
        mvc.perform(put("/api/admin/inventory/{id}/replenishment-target", id)
                .header("Authorization", token(customer)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedTarget\":null,\"replenishmentTarget\":3}"))
            .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/inventory/{id}/replenishment-target", id)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        target(id, null, 0).andExpect(status().isOk())
            .andExpect(jsonPath("$.replenishmentTarget").value(0))
            .andExpect(jsonPath("$.suggestedOrderQuantity").value(0));
        target(id, null, 3).andExpect(status().isConflict());
        for (String value : new String[]{"-1", "1.5", "2147483648"}) {
            target(id, "0", value).andExpect(status().isBadRequest());
        }
        mvc.perform(put("/api/admin/inventory/{id}/replenishment-target", id)
                .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false,\"expectedTarget\":0,\"replenishmentTarget\":4}"))
            .andExpect(status().isBadRequest());
        target(id, 0, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.replenishmentTarget").doesNotExist())
            .andExpect(jsonPath("$.suggestedOrderQuantity").doesNotExist());
        target(id, null, Integer.MAX_VALUE).andExpect(status().isOk())
            .andExpect(jsonPath("$.suggestedOrderQuantity").value(Integer.MAX_VALUE - 1));
        assertThat(outbox.findByEventKey("low-stock:" + id + ":1:" + admin.getId())).isEmpty();
    }

    @Test
    void sumsLargeOutstandingAmountsWithoutIntegerOverflow() throws Exception {
        long id = product("LARGE", 0);
        target(id, null, Integer.MAX_VALUE).andExpect(status().isOk());
        order(id, Integer.MAX_VALUE, null, 0);
        order(id, Integer.MAX_VALUE, null, 0);
        order(id, Integer.MAX_VALUE, null, 0);
        assertItem(prefix + "-LARGE", "6442450941", 0, 0);

        Product product = new Product();
        product.setStockQuantity(1);
        product.setReplenishmentTarget(Integer.MAX_VALUE);
        assertThat(new InventoryItemDTO(product, new BigInteger("9007199254740993")).incomingQuantity())
            .isEqualTo("9007199254740993");
        assertThat(new InventoryItemDTO(product, new BigInteger("9007199254740993")).suggestedOrderQuantity())
            .isZero();
    }

    private void assertItem(String sku, String incoming, int suggested, int stock) throws Exception {
        mvc.perform(get("/api/admin/inventory").header("Authorization", token(admin)).param("q", sku))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].incomingQuantity").value(incoming))
            .andExpect(jsonPath("$.items[0].suggestedOrderQuantity").value(suggested))
            .andExpect(jsonPath("$.items[0].stockQuantity").value(stock));
    }

    private org.springframework.test.web.servlet.ResultActions target(long id, Integer expected, Integer value) throws Exception {
        return target(id, String.valueOf(expected), String.valueOf(value));
    }

    private org.springframework.test.web.servlet.ResultActions target(long id, String expected, String value) throws Exception {
        return mvc.perform(put("/api/admin/inventory/{id}/replenishment-target", id)
            .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":" + !value.equals("null") + ",\"expectedTarget\":" + expected
                + ",\"replenishmentTarget\":" + value + "}"));
    }

    private void point(long id, int point) throws Exception {
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", id).header("Authorization", token(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedReorderPoint\":null,\"reorderPoint\":" + point + "}"))
            .andExpect(status().isOk());
    }

    private JsonNode order(long id, int quantity, Long other, int otherQuantity) throws Exception {
        String lines = "{\"productId\":" + id + ",\"quantity\":" + quantity + "}"
            + (other == null ? "" : ",{\"productId\":" + other + ",\"quantity\":" + otherQuantity + "}");
        String body = mvc.perform(post("/api/admin/purchase-orders").header("Authorization", token(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"supplier\":\"Supplier\",\"lines\":[" + lines + "]}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return mapper.readTree(body);
    }

    private String receipt(long line, int expected, int quantity) {
        return "{\"lineId\":" + line + ",\"requestKey\":\"" + UUID.randomUUID()
            + "\",\"expectedReceived\":" + expected + ",\"quantity\":" + quantity + "}";
    }

    private void receive(long id, String body) throws Exception {
        mvc.perform(post("/api/admin/purchase-orders/{id}/receipts", id).header("Authorization", token(admin))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
    }

    private void cancel(long id) throws Exception {
        mvc.perform(post("/api/admin/purchase-orders/{id}/cancel", id).header("Authorization", token(admin)))
            .andExpect(status().isOk());
    }

    private long product(String suffix, int stock) {
        return products.createProduct(new ProductRequestDTO(prefix + "-" + suffix,
            "Planning product", BigDecimal.TEN, stock)).id();
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("planning-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String token(User user) { return "Bearer " + jwt.generateToken(user); }
}
