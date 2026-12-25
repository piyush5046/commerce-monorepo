package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductVariantRequestDTO;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.ShippingAddress;
import com.example.commerce.entity.User;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.ShippingAddressRepository;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:low_stock_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class LowStockAlertIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired ShippingAddressRepository addresses;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired ProductService products;
    @Autowired JwtService jwt;

    User admin;
    User otherAdmin;
    User customer;
    String prefix;

    @BeforeEach
    void setUp() {
        admin = user(Role.ADMIN);
        otherAdmin = user(Role.ADMIN);
        customer = user(Role.CUSTOMER);
        prefix = "LOW-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void configuresSkuPointsAndPrioritizesTheReplenishmentQueue() throws Exception {
        long root = product("ROOT", 3);
        long variant = products.createVariant(root, new ProductVariantRequestDTO(
            prefix + "-BLUE", "M", "Blue", BigDecimal.TEN, 2)).id();
        long zero = product("ZERO", 0);
        long disabled = product("DISABLED", 0);

        mvc.perform(get("/api/admin/inventory").param("status", "reorder"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/inventory").header("Authorization", token(customer)).param("status", "reorder"))
            .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", root)
                .header("Authorization", token(customer)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"reorderPoint\":3}"))
            .andExpect(status().isForbidden());
        setPoint(root, null, 3).andExpect(status().isOk()).andExpect(jsonPath("$.reorderPoint").value(3));
        setPoint(variant, null, 5).andExpect(status().isOk()).andExpect(jsonPath("$.reorderPoint").value(5));
        setPoint(zero, null, 0).andExpect(status().isOk());

        mvc.perform(get("/api/admin/inventory").header("Authorization", token(admin))
                .param("status", "reorder").param("q", prefix).param("size", "2"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.items[0].id").value(variant))
            .andExpect(jsonPath("$.items[1].id").value(zero));
        mvc.perform(get("/api/admin/inventory").header("Authorization", token(admin))
                .param("status", "reorder").param("q", prefix).param("size", "2").param("page", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(root));
        assertThat(alert(root, 1, admin)).isPresent();
        assertThat(alert(root, 1, otherAdmin)).isPresent();
        assertThat(alert(disabled, 1, admin)).isEmpty();
        assertThat(alert(variant, 1, admin).orElseThrow().getBodyText()).contains("Size: M, Color: Blue");

        setPoint(root, null, 4).andExpect(status().isConflict());
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", root)
                .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedReorderPoint\":3,\"reorderPoint\":1.5}"))
            .andExpect(status().isBadRequest());
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", root)
                .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedReorderPoint\":3}"))
            .andExpect(status().isBadRequest());
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", root)
                .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedReorderPoint\":3,\"reorderPoint\":-1}"))
            .andExpect(status().isBadRequest());
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", root)
                .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"expectedReorderPoint\":3,\"reorderPoint\":2147483648}"))
            .andExpect(status().isBadRequest());
        mvc.perform(put("/api/admin/inventory/{id}/reorder-point", root)
                .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false,\"expectedReorderPoint\":3,\"reorderPoint\":0}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void sendsOncePerEpisodeAndRearmsOnRecoveryOrDisabling() throws Exception {
        long product = product("ROOT", 5);
        setPoint(product, null, 3).andExpect(status().isOk());
        assertThat(alert(product, 1, admin)).isEmpty();

        stock(product, 5, 3).andExpect(status().isOk());
        assertThat(alert(product, 1, admin)).isPresent();
        assertThat(alert(product, 1, otherAdmin)).isPresent();
        assertThat(alert(product, 1, customer)).isEmpty();
        stock(product, 3, 2).andExpect(status().isOk());
        setPoint(product, 3, 4).andExpect(status().isOk());
        assertThat(alert(product, 2, admin)).isEmpty();
        stock(product, 2, 5).andExpect(status().isOk());
        stock(product, 5, 4).andExpect(status().isOk());
        assertThat(alert(product, 2, admin)).isPresent();

        setPoint(product, 4, null).andExpect(status().isOk());
        setPoint(product, null, 4).andExpect(status().isOk());
        assertThat(alert(product, 3, admin)).isPresent();
        assertThat(alert(product, 1, admin).orElseThrow().getBodyText()).contains("Stock at alert: 3");
    }

    @Test
    void thresholdChangesRearmOnlyAfterTheSkuIsNoLongerLow() throws Exception {
        long product = product("ROOT", 2);
        setPoint(product, null, 3).andExpect(status().isOk());
        setPoint(product, 3, 5).andExpect(status().isOk());
        assertThat(alert(product, 2, admin)).isEmpty();
        setPoint(product, 5, 1).andExpect(status().isOk());
        setPoint(product, 1, 2).andExpect(status().isOk());
        assertThat(alert(product, 2, admin)).isPresent();
    }

    @Test
    void detectsProductEditsAndCheckoutCancellationAndIdempotentRetries() throws Exception {
        long product = product("ROOT", 5);
        long edited = product("EDIT", 5);
        setPoint(edited, null, 3).andExpect(status().isOk());
        products.updateProduct(edited, new ProductRequestDTO(prefix + "-EDIT", "Test product", BigDecimal.TEN, 3));
        assertThat(alert(edited, 1, admin)).isPresent();
        long variant = products.createVariant(product, new ProductVariantRequestDTO(
            prefix + "-RED", "L", "Red", BigDecimal.TEN, 5)).id();
        setPoint(product, null, 3).andExpect(status().isOk());
        setPoint(variant, null, 3).andExpect(status().isOk());
        products.updateVariant(product, variant,
            new ProductVariantRequestDTO(prefix + "-RED", "L", "Red", BigDecimal.TEN, 3));
        assertThat(alert(variant, 1, admin)).isPresent();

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
        long addressId = addresses.saveAndFlush(address).getId();
        String body = "{\"shippingAddressId\":" + addressId + ",\"items\":[{\"productId\":"
            + product + ",\"quantity\":2}]}";
        String key = UUID.randomUUID().toString();
        String order = mvc.perform(post("/api/orders").header("Authorization", token(customer))
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = mapper.readTree(order).get("id").asLong();
        assertThat(alert(product, 1, admin)).isPresent();
        mvc.perform(post("/api/orders").header("Authorization", token(customer))
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated());
        assertThat(alert(product, 2, admin)).isEmpty();
        mvc.perform(post("/api/orders/{id}/cancel", orderId).header("Authorization", token(customer)))
            .andExpect(status().isOk());
        mvc.perform(post("/api/orders").header("Authorization", token(customer))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated());
        assertThat(alert(product, 2, admin)).isPresent();
    }

    private org.springframework.test.web.servlet.ResultActions setPoint(long id, Integer expected, Integer point)
        throws Exception {
        return mvc.perform(put("/api/admin/inventory/{id}/reorder-point", id)
            .header("Authorization", token(admin)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"enabled\":" + (point != null) + ",\"expectedReorderPoint\":" + expected
                + ",\"reorderPoint\":" + point + "}"));
    }

    private org.springframework.test.web.servlet.ResultActions stock(long id, int expected, int quantity)
        throws Exception {
        return mvc.perform(put("/api/admin/inventory/{id}", id).header("Authorization", token(admin))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"expectedStock\":" + expected + ",\"stockQuantity\":" + quantity + "}"));
    }

    private java.util.Optional<com.example.commerce.entity.NotificationOutboxEntry> alert(long id, int generation, User user) {
        return outbox.findByEventKey("low-stock:" + id + ":" + generation + ":" + user.getId());
    }

    private long product(String suffix, int stock) {
        return products.createProduct(new ProductRequestDTO(prefix + "-" + suffix,
            "Test product", BigDecimal.TEN, stock)).id();
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("low-stock-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String token(User user) {
        return "Bearer " + jwt.generateToken(user);
    }
}
