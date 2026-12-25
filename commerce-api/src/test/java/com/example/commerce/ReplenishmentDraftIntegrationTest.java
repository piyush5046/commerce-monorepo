package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.Supplier;
import com.example.commerce.entity.User;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.SupplierRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:replenishment_drafts_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
class ReplenishmentDraftIntegrationTest {
    private static final String PATH = "/api/admin/inventory/replenishment-drafts";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired SupplierRepository suppliers;
    @Autowired ProductRepository products;
    @Autowired JwtService jwt;
    @Autowired JdbcTemplate jdbc;
    User admin;
    User otherAdmin;
    User customer;

    @BeforeEach
    void setUp() {
        admin = user(Role.ADMIN);
        otherAdmin = user(Role.ADMIN);
        customer = user(Role.CUSTOMER);
    }

    @Test
    void draftsArePrivateAndGuardedAcrossUpdatesAndDeletion() throws Exception {
        long supplier = supplier();
        long product = product();
        String body = body(supplier, product, "5");
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH).header("Authorization", token(customer))).andExpect(status().isForbidden());
        mvc.perform(post(PATH).header("Authorization", token(customer)).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        mvc.perform(options(PATH + "/1").header("Origin", "http://localhost:4200")
            .header("Access-Control-Request-Method", "DELETE")
            .header("Access-Control-Request-Headers", "authorization"))
            .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
        long id = id(create(admin, body).andExpect(status().isCreated())
            .andExpect(jsonPath("$.revision").value(0))
            .andExpect(jsonPath("$.lines[0].quantity").value(5)));
        mvc.perform(get(PATH).header("Authorization", token(admin))).andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(PATH).header("Authorization", token(otherAdmin))).andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(PATH + "/{id}", id).header("Authorization", token(otherAdmin))).andExpect(status().isNotFound());
        update(otherAdmin, id, updateBody(0, product, "2")).andExpect(status().isNotFound());
        convert(otherAdmin, id, 0).andExpect(status().isNotFound());
        mvc.perform(delete(PATH + "/{id}", id).param("expectedRevision", "0").header("Authorization", token(otherAdmin)))
            .andExpect(status().isNotFound());
        update(admin, id, updateBody(0, product, "null")).andExpect(status().isOk())
            .andExpect(jsonPath("$.revision").value(1)).andExpect(jsonPath("$.lines[0].quantity").doesNotExist());
        update(admin, id, updateBody(0, product, "3")).andExpect(status().isConflict());
        convert(admin, id, 1).andExpect(status().isConflict());
        mvc.perform(delete(PATH + "/{id}", id).param("expectedRevision", "0").header("Authorization", token(admin)))
            .andExpect(status().isConflict());
        mvc.perform(delete(PATH + "/{id}", id).param("expectedRevision", "1").header("Authorization", token(admin)))
            .andExpect(status().isNoContent());
        mvc.perform(get(PATH + "/{id}", id).header("Authorization", token(admin))).andExpect(status().isNotFound());
    }

    @Test
    void refreshesSuggestionsWithoutChangingQuantityAndConversionIsIdempotent() throws Exception {
        long supplier = supplier();
        long product = product();
        long id = id(create(admin, body(supplier, product, "5")).andExpect(status().isCreated())
            .andExpect(jsonPath("$.lines[0].inventory.suggestedOrderQuantity").value(8)));
        mvc.perform(put("/api/admin/inventory/{id}", product).header("Authorization", token(admin))
            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedStock\":2,\"stockQuantity\":4}"))
            .andExpect(status().isOk());
        mvc.perform(post("/api/admin/purchase-orders").header("Authorization", token(admin))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"supplier\":\"Other\",\"lines\":[{\"productId\":" + product + ",\"quantity\":2}]}"))
            .andExpect(status().isCreated());
        mvc.perform(get(PATH + "/{id}", id).header("Authorization", token(admin))).andExpect(status().isOk())
            .andExpect(jsonPath("$.lines[0].quantity").value(5))
            .andExpect(jsonPath("$.lines[0].inventory.stockQuantity").value(4))
            .andExpect(jsonPath("$.lines[0].inventory.incomingQuantity").value("2"))
            .andExpect(jsonPath("$.lines[0].inventory.suggestedOrderQuantity").value(4));
        long order = id(convert(admin, id, 0).andExpect(status().isOk())
            .andExpect(jsonPath("$.supplierId").value(supplier)).andExpect(jsonPath("$.lines[0].orderedQuantity").value(5)));
        assertThat(id(convert(admin, id, 0).andExpect(status().isOk()))).isEqualTo(order);
        convert(admin, id, 1).andExpect(status().isConflict());
        update(admin, id, updateBody(0, product, "3")).andExpect(status().isConflict());
        mvc.perform(delete(PATH + "/{id}", id).param("expectedRevision", "0").header("Authorization", token(admin)))
            .andExpect(status().isConflict());
        mvc.perform(get(PATH + "/{id}", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.purchaseOrderId").value(order));
        assertThat(products.findById(product).orElseThrow().getStockQuantity()).isEqualTo(4);
    }

    @Test
    void validatesLinesAndKeepsDeletedSkusVisible() throws Exception {
        long supplier = supplier();
        long product = product();
        create(admin, body(supplier, product, "1.5")).andExpect(status().isBadRequest());
        create(admin, body(supplier, product, "0")).andExpect(status().isBadRequest());
        create(admin, "{\"supplierId\":" + supplier + ",\"lines\":[{\"productId\":" + product
            + ",\"quantity\":1},{\"productId\":" + product + ",\"quantity\":2}]}").andExpect(status().isBadRequest());
        long id = id(create(admin, body(supplier, product, "2")).andExpect(status().isCreated()));
        products.deleteById(product);
        products.flush();
        mvc.perform(get(PATH + "/{id}", id).header("Authorization", token(admin))).andExpect(status().isOk())
            .andExpect(jsonPath("$.lines[0].sku").exists()).andExpect(jsonPath("$.lines[0].inventory").doesNotExist());
        update(admin, id, updateBody(0, product, "3")).andExpect(status().isOk());
        convert(admin, id, 1).andExpect(status().isNotFound());
        mvc.perform(get(PATH + "/{id}", id).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.purchaseOrderId").doesNotExist());
    }

    @Test
    void concurrentConversionReturnsOneOrder() throws Exception {
        long supplier = supplier();
        long product = product();
        long id = id(create(admin, body(supplier, product, "2")).andExpect(status().isCreated()));
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> { start.await(); return id(convert(admin, id, 0).andExpect(status().isOk())); });
            var second = executor.submit(() -> { start.await(); return id(convert(admin, id, 0).andExpect(status().isOk())); });
            start.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS));
            assertThat(jdbc.queryForObject("select count(*) from purchase_orders where supplier_id = ?", Long.class, supplier))
                .isEqualTo(1);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void updatingLinesPreservesSnapshotsAndArchivedSuppliersCannotBeConverted() throws Exception {
        long supplier = supplier();
        long first = product();
        long second = product();
        long id = id(create(admin, body(supplier, first, "2")).andExpect(status().isCreated()));
        update(admin, id, "{\"expectedRevision\":0,\"lines\":[{\"productId\":" + first
            + ",\"quantity\":4},{\"productId\":" + second + ",\"quantity\":null}]}").andExpect(status().isOk())
            .andExpect(jsonPath("$.revision").value(1)).andExpect(jsonPath("$.lines.length()").value(2));
        update(admin, id, updateBody(1, second, "3")).andExpect(status().isOk())
            .andExpect(jsonPath("$.revision").value(2)).andExpect(jsonPath("$.lines.length()").value(1));
        Supplier archived = suppliers.findById(supplier).orElseThrow();
        archived.setActive(false);
        suppliers.saveAndFlush(archived);
        convert(admin, id, 2).andExpect(status().isConflict());
        mvc.perform(get(PATH + "/{id}", id).header("Authorization", token(admin))).andExpect(status().isOk())
            .andExpect(jsonPath("$.supplierActive").value(false)).andExpect(jsonPath("$.purchaseOrderId").doesNotExist());
        archived.setActive(true);
        suppliers.saveAndFlush(archived);
        convert(admin, id, 2).andExpect(status().isOk()).andExpect(jsonPath("$.lines[0].productId").value(second));
    }

    @Test
    void concurrentUpdatesCannotOverwriteEachOther() throws Exception {
        long supplier = supplier();
        long product = product();
        long id = id(create(admin, body(supplier, product, "2")).andExpect(status().isCreated()));
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> {
                start.await();
                return update(admin, id, updateBody(0, product, "3")).andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return update(admin, id, updateBody(0, product, "4")).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(java.util.List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(200, 409);
            mvc.perform(get(PATH + "/{id}", id).header("Authorization", token(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1));
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void conversionAndEditOfTheSameRevisionCannotBothSucceed() throws Exception {
        long supplier = supplier();
        long product = product();
        long id = id(create(admin, body(supplier, product, "2")).andExpect(status().isCreated()));
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var edit = executor.submit(() -> {
                start.await();
                return update(admin, id, updateBody(0, product, "3")).andReturn().getResponse().getStatus();
            });
            var convert = executor.submit(() -> {
                start.await();
                return convert(admin, id, 0).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(java.util.List.of(edit.get(15, TimeUnit.SECONDS), convert.get(15, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(200, 409);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private ResultActions create(User actor, String body) throws Exception {
        return mvc.perform(post(PATH).header("Authorization", token(actor)).contentType(MediaType.APPLICATION_JSON).content(body));
    }
    private ResultActions update(User actor, long id, String body) throws Exception {
        return mvc.perform(put(PATH + "/{id}", id).header("Authorization", token(actor))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }
    private ResultActions convert(User actor, long id, long revision) throws Exception {
        return mvc.perform(post(PATH + "/{id}/convert", id).header("Authorization", token(actor))
            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":" + revision + "}"));
    }
    private String body(long supplier, long product, String quantity) {
        return "{\"supplierId\":" + supplier + ",\"lines\":[{\"productId\":" + product + ",\"quantity\":" + quantity + "}]}";
    }
    private String updateBody(long revision, long product, String quantity) {
        return "{\"expectedRevision\":" + revision + ",\"lines\":[{\"productId\":" + product + ",\"quantity\":" + quantity + "}]}";
    }
    private long id(ResultActions result) throws Exception {
        JsonNode node = mapper.readTree(result.andReturn().getResponse().getContentAsString());
        return node.get("id").asLong();
    }
    private long supplier() {
        return suppliers.saveAndFlush(new Supplier("Supplier " + UUID.randomUUID(), null, null, null)).getId();
    }
    private long product() {
        Product product = new Product();
        product.setSku("DRAFT-" + UUID.randomUUID());
        product.setName("Draft SKU");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(2);
        product.setReplenishmentTarget(10);
        return products.saveAndFlush(product).getId();
    }
    private User user(Role role) {
        User user = new User();
        user.setEmail("draft-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }
    private String token(User user) { return "Bearer " + jwt.generateToken(user); }
}
