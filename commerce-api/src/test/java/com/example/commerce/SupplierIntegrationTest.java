package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Product;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.ProductRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:supplier_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
class SupplierIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired ProductRepository products;
    @Autowired JwtService jwt;
    User admin;
    User customer;

    @BeforeEach
    void setUp() {
        admin = user(Role.ADMIN);
        customer = user(Role.CUSTOMER);
    }

    @Test
    void directoryIsAdminOnlyValidatedPaginatedAndSupportsGuardedEditsAndArchive() throws Exception {
        String base = "/api/admin/suppliers";
        mvc.perform(get("/admin/suppliers")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
        mvc.perform(get(base)).andExpect(status().isUnauthorized());
        mvc.perform(get(base).header("Authorization", token(customer))).andExpect(status().isForbidden());
        mvc.perform(post(base).header("Authorization", token(customer)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Supplier\"}")).andExpect(status().isForbidden());
        mvc.perform(put(base + "/1/status").header("Authorization", token(customer))
            .contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":0,\"active\":false}"))
            .andExpect(status().isForbidden());
        mvc.perform(options(base + "/1/status").header("Origin", "http://localhost:4200")
                .header("Access-Control-Request-Method", "PUT")
                .header("Access-Control-Request-Headers", "authorization,content-type"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
        create("{\"name\":\"  \"}").andExpect(status().isBadRequest());
        create("{\"name\":\"Supplier\",\"email\":\"not-an-email\"}").andExpect(status().isBadRequest());
        create(mapper.writeValueAsString(java.util.Map.of("name", "x".repeat(201)))).andExpect(status().isBadRequest());
        mvc.perform(get(base).header("Authorization", token(admin)).param("size", "101"))
            .andExpect(status().isBadRequest());
        mvc.perform(get(base).header("Authorization", token(admin)).param("status", "invalid"))
            .andExpect(status().isBadRequest());
        mvc.perform(get(base + "/{id}", Long.MAX_VALUE).header("Authorization", token(admin)))
            .andExpect(status().isNotFound());

        String prefix = "A" + UUID.randomUUID();
        long first = id(create("{\"name\":\" " + prefix + " \",\"contactName\":\" Jane \","
            + "\"email\":\"jane@example.com\",\"phone\":\" 555 \"}").andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value(prefix)).andExpect(jsonPath("$.contactName").value("Jane"))
            .andExpect(jsonPath("$.phone").value("555")).andExpect(jsonPath("$.revision").value(0)));
        long second = id(create("{\"name\":\"" + prefix + "\"}").andExpect(status().isCreated()));
        mvc.perform(get(base).header("Authorization", token(admin)).param("q", prefix.toLowerCase())
                .param("page", "0").param("size", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.items[0].id").value(first));
        mvc.perform(get(base).header("Authorization", token(admin)).param("q", prefix)
                .param("page", "1").param("size", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(second));
        String renamed = prefix + "-Renamed";
        update(first, "{\"expectedRevision\":0,\"name\":\"" + renamed + "\",\"contactName\":\"\",\"email\":null,\"phone\":null}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1))
            .andExpect(jsonPath("$.contactName").doesNotExist());
        update(first, "{\"expectedRevision\":0,\"name\":\"Stale\"}").andExpect(status().isConflict());
        updateStatus(first, 0, false).andExpect(status().isConflict());
        updateStatus(first, 1, false).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2))
            .andExpect(jsonPath("$.active").value(false));
        updateStatus(first, 2, false).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2));
        mvc.perform(get(base + "/{id}", first).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get(base).header("Authorization", token(admin)).param("q", renamed))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(base).header("Authorization", token(admin)).param("q", renamed).param("status", "all"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        updateStatus(first, 2, true).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(3));
    }

    @Test
    void directoryOrdersKeepSupplierIdentityAndNameSnapshotAndRejectArchivedSuppliers() throws Exception {
        long product = product();
        long supplier = id(create("{\"name\":\"Original supplier\",\"email\":\"buyer@example.com\"}")
            .andExpect(status().isCreated()));
        String lines = "\"lines\":[{\"productId\":" + product + ",\"quantity\":2}]";
        createOrder("{\"supplierId\":" + supplier + ",\"supplier\":\"other\"," + lines + "}")
            .andExpect(status().isBadRequest());
        createOrder("{" + lines + "}").andExpect(status().isBadRequest());
        createOrder("{\"supplierId\":0," + lines + "}").andExpect(status().isBadRequest());
        createOrder("{\"supplierId\":" + Long.MAX_VALUE + "," + lines + "}").andExpect(status().isNotFound());
        long order = id(createOrder("{\"supplierId\":" + supplier + "," + lines + "}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.supplier").value("Original supplier"))
            .andExpect(jsonPath("$.supplierId").value(supplier)));
        long legacy = id(createOrder("{\"supplier\":\"Free text\"," + lines + "}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.supplierId").doesNotExist()));
        mvc.perform(get("/api/admin/purchase-orders").header("Authorization", token(admin)).param("size", "1")
                .param("page", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(order))
            .andExpect(jsonPath("$.items[0].supplierId").value(supplier));
        update(supplier, "{\"expectedRevision\":0,\"name\":\"New supplier\"}").andExpect(status().isOk());
        updateStatus(supplier, 1, false).andExpect(status().isOk());
        createOrder("{\"supplierId\":" + supplier + "," + lines + "}").andExpect(status().isConflict());
        mvc.perform(get("/api/admin/purchase-orders/{id}", order).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.supplier").value("Original supplier"))
            .andExpect(jsonPath("$.supplierId").value(supplier));
        mvc.perform(get("/api/admin/purchase-orders/{id}", legacy).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.supplier").value("Free text"))
            .andExpect(jsonPath("$.supplierId").doesNotExist());
        updateStatus(supplier, 2, true).andExpect(status().isOk());
        createOrder("{\"supplierId\":" + supplier + "," + lines + "}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.supplier").value("New supplier"));
        assertThat(products.findById(product).orElseThrow().getStockQuantity()).isEqualTo(4);
    }

    @Test
    void archiveAndOrderCreationAreSerialized() throws Exception {
        long supplier = id(create("{\"name\":\"Race supplier\"}").andExpect(status().isCreated()));
        long product = product();
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var create = executor.submit(() -> {
                start.await();
                return createOrder("{\"supplierId\":" + supplier + ",\"lines\":[{\"productId\":" + product
                    + ",\"quantity\":1}]}").andReturn().getResponse().getStatus();
            });
            var archive = executor.submit(() -> {
                start.await();
                return updateStatus(supplier, 0, false).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(archive.get(15, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(create.get(15, TimeUnit.SECONDS)).isIn(201, 409);
            createOrder("{\"supplierId\":" + supplier + ",\"lines\":[{\"productId\":" + product
                + ",\"quantity\":1}]}").andExpect(status().isConflict());
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void simultaneousEditsCannotOverwriteEachOther() throws Exception {
        long supplier = id(create("{\"name\":\"Concurrent supplier\"}").andExpect(status().isCreated()));
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> {
                start.await();
                return update(supplier, "{\"expectedRevision\":0,\"name\":\"First\"}")
                    .andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await();
                return update(supplier, "{\"expectedRevision\":0,\"name\":\"Second\"}")
                    .andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(java.util.List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(200, 409);
            mvc.perform(get("/api/admin/suppliers/{id}", supplier).header("Authorization", token(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1));
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void preferredSuppliersAreGuardedPerSkuAndArchivedAssignmentsRemainVisible() throws Exception {
        long root = product();
        Product variant = new Product();
        variant.setSku("SUP-VARIANT-" + UUID.randomUUID());
        variant.setName("Supplier variant");
        variant.setPrice(BigDecimal.TEN);
        variant.setStockQuantity(0);
        variant.setParentProduct(products.findById(root).orElseThrow());
        long variantId = products.saveAndFlush(variant).getId();
        long supplier = id(create("{\"name\":\"Preferred supplier\"}").andExpect(status().isCreated()));
        long other = id(create("{\"name\":\"Other supplier\"}").andExpect(status().isCreated()));
        String path = "/api/admin/inventory/" + root + "/preferred-supplier";
        mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(put(path).header("Authorization", token(customer)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":false}")).andExpect(status().isForbidden());
        preference(root, "{\"enabled\":true,\"supplierId\":0}").andExpect(status().isBadRequest());
        preference(root, "{\"enabled\":false,\"supplierId\":" + supplier + "}").andExpect(status().isBadRequest());
        preference(root, "{\"enabled\":true,\"supplierId\":" + Long.MAX_VALUE + "}").andExpect(status().isNotFound());
        preference(root, "{\"enabled\":true,\"expectedSupplierId\":null,\"supplierId\":" + supplier + "}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.preferredSupplier.id").value(supplier))
            .andExpect(jsonPath("$.preferredSupplier.name").value("Preferred supplier"))
            .andExpect(jsonPath("$.preferredSupplier.active").value(true));
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", root).header("Authorization", token(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedReorderPoint\":null,\"reorderPoint\":4}"))
            .andExpect(status().isOk());
        String sku = products.findById(root).orElseThrow().getSku();
        mvc.perform(get("/api/admin/inventory").header("Authorization", token(admin)).param("status", "reorder").param("q", sku))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].preferredSupplier.id").value(supplier));
        preference(root, "{\"enabled\":true,\"expectedSupplierId\":null,\"supplierId\":" + other + "}")
            .andExpect(status().isConflict());
        mvc.perform(get("/api/admin/inventory").header("Authorization", token(admin)).param("q", variant.getSku()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].preferredSupplier").doesNotExist());
        preference(variantId, "{\"enabled\":true,\"supplierId\":" + other + "}").andExpect(status().isOk());

        String lines = "\"lines\":[{\"productId\":" + root + ",\"quantity\":1}]";
        long order = id(createOrder("{\"supplierId\":" + supplier + "," + lines + "}").andExpect(status().isCreated()));
        update(supplier, "{\"expectedRevision\":0,\"name\":\"Renamed supplier\"}").andExpect(status().isOk());
        updateStatus(supplier, 1, false).andExpect(status().isOk());
        mvc.perform(get("/api/admin/inventory").header("Authorization", token(admin)).param("q", sku))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].preferredSupplier.name").value("Renamed supplier"))
            .andExpect(jsonPath("$.items[0].preferredSupplier.active").value(false));
        preference(variantId, "{\"enabled\":true,\"expectedSupplierId\":" + other + ",\"supplierId\":" + supplier + "}")
            .andExpect(status().isConflict());
        preference(root, "{\"enabled\":false,\"expectedSupplierId\":" + supplier + "}").andExpect(status().isOk())
            .andExpect(jsonPath("$.preferredSupplier").doesNotExist());
        mvc.perform(get("/api/admin/purchase-orders/{id}", order).header("Authorization", token(admin)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.supplier").value("Preferred supplier"));
        assertThat(products.findById(root).orElseThrow().getStockQuantity()).isEqualTo(4);
    }

    @Test
    void simultaneousPreferredSupplierChangesCannotOverwriteEachOther() throws Exception {
        long product = product();
        long first = id(create("{\"name\":\"First preference\"}").andExpect(status().isCreated()));
        long second = id(create("{\"name\":\"Second preference\"}").andExpect(status().isCreated()));
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var one = executor.submit(() -> {
                start.await();
                return preference(product, "{\"enabled\":true,\"supplierId\":" + first + "}")
                    .andReturn().getResponse().getStatus();
            });
            var two = executor.submit(() -> {
                start.await();
                return preference(product, "{\"enabled\":true,\"supplierId\":" + second + "}")
                    .andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(java.util.List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(200, 409);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void archivingAndAssigningPreferredSupplierAreSerialized() throws Exception {
        long product = product();
        long supplier = id(create("{\"name\":\"Preference race\"}").andExpect(status().isCreated()));
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var assign = executor.submit(() -> {
                start.await();
                return preference(product, "{\"enabled\":true,\"supplierId\":" + supplier + "}")
                    .andReturn().getResponse().getStatus();
            });
            var archive = executor.submit(() -> {
                start.await();
                return updateStatus(supplier, 0, false).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(archive.get(15, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(assign.get(15, TimeUnit.SECONDS)).isIn(200, 409);
            preference(product, "{\"enabled\":true,\"supplierId\":" + supplier + "}").andExpect(status().isConflict());
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private ResultActions preference(long product, String body) throws Exception {
        return mvc.perform(put("/api/admin/inventory/{id}/preferred-supplier", product)
            .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post("/api/admin/suppliers").header("Authorization", token(admin))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(long id, String body) throws Exception {
        return mvc.perform(put("/api/admin/suppliers/{id}", id).header("Authorization", token(admin))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions updateStatus(long id, long revision, boolean active) throws Exception {
        return mvc.perform(put("/api/admin/suppliers/{id}/status", id).header("Authorization", token(admin))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"expectedRevision\":" + revision + ",\"active\":" + active + "}"));
    }

    private ResultActions createOrder(String body) throws Exception {
        return mvc.perform(post("/api/admin/purchase-orders").header("Authorization", token(admin))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long id(ResultActions result) throws Exception {
        JsonNode node = mapper.readTree(result.andReturn().getResponse().getContentAsString());
        return node.get("id").asLong();
    }

    private long product() {
        Product product = new Product();
        product.setSku("SUP-" + UUID.randomUUID());
        product.setName("Supplier test SKU");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(4);
        return products.saveAndFlush(product).getId();
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("supplier-test-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String token(User user) { return "Bearer " + jwt.generateToken(user); }
}
