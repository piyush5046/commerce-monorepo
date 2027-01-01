package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.InventoryMovementReason;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.StockAlertSubscription;
import com.example.commerce.entity.User;
import com.example.commerce.repository.InventoryMovementRepository;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.StockAlertSubscriptionRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:cycle_count_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.notifications.enabled=false"
})
@AutoConfigureMockMvc
@Transactional
class InventoryCycleCountIntegrationTest {
    private static final String BASE = "/api/admin/inventory/cycle-counts";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired ProductRepository products;
    @Autowired InventoryMovementRepository movements;
    @Autowired StockAlertSubscriptionRepository subscriptions;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired JwtService jwt;
    String admin;
    String customer;

    @BeforeEach
    void setUp() {
        admin = token(Role.ADMIN);
        customer = token(Role.CUSTOMER);
    }

    @Test
    void recordsReviewsAndApprovesAdjustmentsWithAuditAndSafeRetries() throws Exception {
        long product = product(4);
        long other = product(0);
        String key = UUID.randomUUID().toString();
        String request = "{\"requestKey\":\"" + key + "\",\"productIds\":[" + product + "," + other + "]}";
        JsonNode created = json(postJson(BASE, request).andExpect(status().isCreated())
            .andExpect(jsonPath("$.lines.length()").value(2)));
        long id = created.get("id").asLong();
        long line = created.get("lines").get(0).get("id").asLong();
        long secondLine = created.get("lines").get(1).get("id").asLong();
        postJson(BASE, request).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        postJson(BASE, "{\"requestKey\":\"" + key + "\",\"productIds\":[" + other + "]}")
            .andExpect(status().isConflict());
        String path = BASE + "/" + id + "/lines/" + line;
        postJson(path + "/start", "{\"expectedRevision\":0}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.lines[0].baselineStock").value(4))
            .andExpect(jsonPath("$.lines[0].status").value("COUNTING"));
        postJson(path + "/count", "{\"expectedRevision\":1,\"countedStock\":2}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.lines[0].variance").value(-2))
            .andExpect(jsonPath("$.lines[0].status").value("COUNTED"));
        assertThat(products.findById(product).orElseThrow().getStockQuantity()).isEqualTo(4);
        postJson(path + "/apply", "{\"expectedRevision\":2,\"reason\":\"Damaged stock\"}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.lines[0].status").value("APPLIED"))
            .andExpect(jsonPath("$.lines[0].adjustmentReason").value("Damaged stock"))
            .andExpect(jsonPath("$.lines[0].appliedBy").isNotEmpty());
        postJson(path + "/apply", "{\"expectedRevision\":2,\"reason\":\"Damaged stock\"}")
            .andExpect(status().isConflict());
        assertThat(products.findById(product).orElseThrow().getStockQuantity()).isEqualTo(2);
        var history = movements.findByProductId(product, PageRequest.of(0, 10)).getContent();
        assertThat(history).hasSize(1);
        assertThat(history.getFirst().getReason()).isEqualTo(InventoryMovementReason.CYCLE_COUNT);
        assertThat(history.getFirst().getCycleCountId()).isEqualTo(id);

        String otherPath = BASE + "/" + id + "/lines/" + secondLine;
        postJson(otherPath + "/start", "{\"expectedRevision\":0}").andExpect(status().isOk());
        postJson(otherPath + "/count", "{\"expectedRevision\":1,\"countedStock\":0}").andExpect(status().isOk());
        postJson(otherPath + "/apply", "{\"expectedRevision\":2,\"reason\":\"Verified\"}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.lines[1].variance").value(0));
        assertThat(movements.findByProductId(other, PageRequest.of(0, 10)).getTotalElements()).isZero();
        mvc.perform(get(BASE + "/{id}", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get(BASE).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].appliedCount").value(2));
        mvc.perform(get("/api/admin/inventory/movements").header("Authorization", admin).param("productId", "" + product))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].cycleCountId").value(id));
    }

    @Test
    void detectsInterveningStockChangesEvenWhenQuantityReturnsToTheBaseline() throws Exception {
        long product = product(4);
        JsonNode created = create(product);
        long id = created.get("id").asLong();
        long line = created.get("lines").get(0).get("id").asLong();
        String path = BASE + "/" + id + "/lines/" + line;
        postJson(path + "/start", "{\"expectedRevision\":0}").andExpect(status().isOk());
        updateStock(product, 4, 5);
        updateStock(product, 5, 4);
        mvc.perform(get(BASE + "/{id}", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.lines[0].stale").value(true));
        postJson(path + "/count", "{\"expectedRevision\":1,\"countedStock\":3}").andExpect(status().isConflict());
        postJson(path + "/start", "{\"expectedRevision\":1}").andExpect(status().isOk())
            .andExpect(jsonPath("$.lines[0].stale").value(false));
        postJson(path + "/count", "{\"expectedRevision\":2,\"countedStock\":3}").andExpect(status().isOk());
        updateStock(product, 4, 6);
        postJson(path + "/apply", "{\"expectedRevision\":3,\"reason\":\"Recount\"}").andExpect(status().isConflict());
        assertThat(products.findById(product).orElseThrow().getStockQuantity()).isEqualTo(6);
    }

    @Test
    void preventsCountingOrApprovalWhenSkuIdentityChanges() throws Exception {
        long productId = product(4);
        JsonNode count = create(productId);
        long id = count.get("id").asLong();
        long line = count.get("lines").get(0).get("id").asLong();
        String path = BASE + "/" + id + "/lines/" + line;
        postJson(path + "/start", "{\"expectedRevision\":0}").andExpect(status().isOk());
        postJson(path + "/count", "{\"expectedRevision\":1,\"countedStock\":2}").andExpect(status().isOk());
        Product product = products.findById(productId).orElseThrow();
        product.setSku("RENAMED-" + UUID.randomUUID());
        products.saveAndFlush(product);
        mvc.perform(get(BASE + "/{id}", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.lines[0].identityChanged").value(true));
        postJson(path + "/apply", "{\"expectedRevision\":2,\"reason\":\"Correction\"}").andExpect(status().isConflict());
        postJson(path + "/start", "{\"expectedRevision\":2}").andExpect(status().isConflict());
        assertThat(products.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(4);
    }

    @Test
    void deletedSkuRemainsVisibleButCannotBeAdjusted() throws Exception {
        long product = product(4);
        JsonNode count = create(product);
        long id = count.get("id").asLong();
        long line = count.get("lines").get(0).get("id").asLong();
        String path = BASE + "/" + id + "/lines/" + line;
        postJson(path + "/start", "{\"expectedRevision\":0}").andExpect(status().isOk());
        products.deleteById(product);
        products.flush();
        mvc.perform(get(BASE + "/{id}", id).header("Authorization", admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.lines[0].sku").isNotEmpty())
            .andExpect(jsonPath("$.lines[0].currentStock").isEmpty())
            .andExpect(jsonPath("$.lines[0].stale").value(true));
        postJson(path + "/count", "{\"expectedRevision\":1,\"countedStock\":2}").andExpect(status().isNotFound());
    }

    @Test
    void validatesAuthorizationRevisionsAndClosedSessions() throws Exception {
        long product = product(3);
        mvc.perform(get("/admin/inventory/cycle-counts")).andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE).header("Authorization", customer)).andExpect(status().isForbidden());
        mvc.perform(post(BASE).header("Authorization", customer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestKey\":\"" + UUID.randomUUID() + "\",\"productIds\":[" + product + "]}"))
            .andExpect(status().isForbidden());
        postJson(BASE, "{\"requestKey\":\"" + UUID.randomUUID() + "\",\"productIds\":[" + product + "," + product + "]}")
            .andExpect(status().isBadRequest());
        JsonNode created = create(product);
        long id = created.get("id").asLong();
        long line = created.get("lines").get(0).get("id").asLong();
        String path = BASE + "/" + id + "/lines/" + line;
        postJson(path + "/count", "{\"expectedRevision\":0,\"countedStock\":1}").andExpect(status().isConflict());
        postJson(path + "/start", "{\"expectedRevision\":0}").andExpect(status().isOk());
        postJson(path + "/start", "{\"expectedRevision\":0}").andExpect(status().isConflict());
        postJson(path + "/count", "{\"expectedRevision\":1,\"countedStock\":1.5}").andExpect(status().isBadRequest());
        postJson(path + "/count", "{\"expectedRevision\":1,\"countedStock\":-1}").andExpect(status().isBadRequest());
        postJson(path + "/apply", "{\"expectedRevision\":1,\"reason\":\" \"}").andExpect(status().isBadRequest());
        postJson(BASE + "/" + id + "/close", "{\"confirmed\":false}").andExpect(status().isBadRequest());
        postJson(BASE + "/" + id + "/close", "{\"confirmed\":true}").andExpect(status().isOk());
        postJson(BASE + "/" + id + "/close", "{\"confirmed\":true}").andExpect(status().isOk());
        postJson(path + "/count", "{\"expectedRevision\":1,\"countedStock\":1}").andExpect(status().isConflict());
        assertThat(products.findById(product).orElseThrow().getStockQuantity()).isEqualTo(3);
    }

    @Test
    void approvingVariantRestockAndShortageUsesExistingAlerts() throws Exception {
        Product root = products.findById(product(5)).orElseThrow();
        Product variant = new Product();
        variant.setSku("VAR-COUNT-" + UUID.randomUUID());
        variant.setName(root.getName());
        variant.setPrice(BigDecimal.TEN);
        variant.setParentProduct(root);
        variant.setVariantSize("M");
        variant.setStockQuantity(0);
        variant.setReorderPoint(1);
        variant = products.saveAndFlush(variant);
        long variantId = variant.getId();
        User subscriber = new User();
        subscriber.setEmail("subscriber-" + UUID.randomUUID() + "@example.com");
        subscriber.setPasswordHash("unused");
        subscriber.setRole(Role.CUSTOMER);
        subscriber = users.saveAndFlush(subscriber);
        StockAlertSubscription subscription = new StockAlertSubscription();
        subscription.setProduct(variant);
        subscription.setUser(subscriber);
        subscription = subscriptions.saveAndFlush(subscription);

        JsonNode count = create(variant.getId());
        String path = BASE + "/" + count.get("id").asLong() + "/lines/" + count.get("lines").get(0).get("id").asLong();
        postJson(path + "/start", "{\"expectedRevision\":0}").andExpect(status().isOk());
        postJson(path + "/count", "{\"expectedRevision\":1,\"countedStock\":3}").andExpect(status().isOk());
        postJson(path + "/apply", "{\"expectedRevision\":2,\"reason\":\"Found stock\"}").andExpect(status().isOk());
        assertThat(outbox.existsByEventKey("stock-alert:" + subscription.getId() + ":1")).isTrue();
        assertThat(subscriptions.findById(subscription.getId()).orElseThrow().isActive()).isFalse();
        assertThat(products.findById(root.getId()).orElseThrow().getStockQuantity()).isEqualTo(5);

        JsonNode second = create(variant.getId());
        String next = BASE + "/" + second.get("id").asLong() + "/lines/" + second.get("lines").get(0).get("id").asLong();
        postJson(next + "/start", "{\"expectedRevision\":0}").andExpect(status().isOk());
        postJson(next + "/count", "{\"expectedRevision\":1,\"countedStock\":1}").andExpect(status().isOk());
        postJson(next + "/apply", "{\"expectedRevision\":2,\"reason\":\"Missing stock\"}").andExpect(status().isOk());
        assertThat(products.findById(variant.getId()).orElseThrow().getLowStockAlertGeneration()).isEqualTo(1);
        assertThat(outbox.findAll().stream().anyMatch(entry ->
            entry.getEventKey().startsWith("low-stock:" + variantId + ":1:"))).isTrue();
    }

    private JsonNode create(long product) throws Exception {
        return json(postJson(BASE, "{\"requestKey\":\"" + UUID.randomUUID() + "\",\"productIds\":[" + product + "]}")
            .andExpect(status().isCreated()));
    }

    private ResultActions postJson(String path, String content) throws Exception {
        return mvc.perform(post(path).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(content));
    }

    private void updateStock(long product, int expected, int stock) throws Exception {
        mvc.perform(put("/api/admin/inventory/{id}", product).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedStock\":" + expected + ",\"stockQuantity\":" + stock + "}"))
            .andExpect(status().isOk());
    }

    private long product(int stock) {
        Product product = new Product();
        product.setSku("COUNT-" + UUID.randomUUID());
        product.setName("Count item");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(stock);
        return products.saveAndFlush(product).getId();
    }

    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String token(Role role) {
        User user = new User();
        user.setEmail("count-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return "Bearer " + jwt.generateToken(users.saveAndFlush(user));
    }
}
