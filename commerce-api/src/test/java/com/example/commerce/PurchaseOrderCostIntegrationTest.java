package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
    "spring.datasource.url=jdbc:h2:mem:purchase_cost_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
class PurchaseOrderCostIntegrationTest {
    private static final String ORDERS = "/api/admin/purchase-orders";
    private static final String DRAFTS = "/api/admin/inventory/replenishment-drafts";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired SupplierRepository suppliers;
    @Autowired ProductRepository products;
    @Autowired JwtService jwt;
    User admin;

    @BeforeEach
    void setUp() {
        admin = new User();
        admin.setEmail("cost-test-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("unused");
        admin.setRole(Role.ADMIN);
        admin = users.saveAndFlush(admin);
    }

    @Test
    void storesExactEstimatesAndPreservesThemThroughReceiptsAndCancellation() throws Exception {
        long first = product();
        long second = product();
        JsonNode order = json(createOrder("{\"supplier\":\"Supplier\",\"costCurrency\":\"usd\",\"lines\":["
            + "{\"productId\":" + first + ",\"quantity\":2,\"unitCost\":\"12.50\"},"
            + "{\"productId\":" + second + ",\"quantity\":3,\"unitCost\":\"0.03\"}]}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.costCurrency").value("USD"))
            .andExpect(jsonPath("$.lines[0].unitCost").value("12.50"))
            .andExpect(jsonPath("$.lines[1].estimatedLineTotal").value("0.09"))
            .andExpect(jsonPath("$.estimatedTotal").value("25.09")));
        long id = order.get("id").asLong();
        long line = order.get("lines").get(0).get("id").asLong();
        mvc.perform(post(ORDERS + "/{id}/receipts", id).header("Authorization", token())
            .contentType(MediaType.APPLICATION_JSON).content("{\"lineId\":" + line
                + ",\"requestKey\":\"" + UUID.randomUUID() + "\",\"expectedReceived\":0,\"quantity\":1}"))
            .andExpect(status().isOk());
        mvc.perform(post(ORDERS + "/{id}/cancel", id).header("Authorization", token())).andExpect(status().isOk());
        mvc.perform(get(ORDERS + "/{id}", id).header("Authorization", token())).andExpect(status().isOk())
            .andExpect(jsonPath("$.costCurrency").value("USD"))
            .andExpect(jsonPath("$.estimatedTotal").value("25.09"))
            .andExpect(jsonPath("$.lines[0].unitCost").value("12.50"));
        assertThat(products.findById(first).orElseThrow().getStockQuantity()).isEqualTo(5);
    }

    @Test
    void reportsUnknownForMissingCostsAndHandlesLargeExactTotals() throws Exception {
        long first = product();
        long second = product();
        createOrder("{\"supplier\":\"Supplier\",\"lines\":[{\"productId\":" + first + ",\"quantity\":1}]}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.costCurrency").doesNotExist())
            .andExpect(jsonPath("$.estimatedTotal").doesNotExist()).andExpect(jsonPath("$.lines[0].unitCost").doesNotExist());
        createOrder("{\"supplier\":\"Supplier\",\"costCurrency\":\"USD\",\"lines\":["
            + "{\"productId\":" + first + ",\"quantity\":1,\"unitCost\":\"0.00\"},"
            + "{\"productId\":" + second + ",\"quantity\":1}]}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.estimatedTotal").doesNotExist())
            .andExpect(jsonPath("$.lines[0].estimatedLineTotal").value("0.00"));
        createOrder("{\"supplier\":\"Supplier\",\"costCurrency\":\"USD\",\"lines\":[{\"productId\":" + first
            + ",\"quantity\":2147483647,\"unitCost\":\"9999999999.99\"}]}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.estimatedTotal").value("21474836469978525163.53"));
    }

    @Test
    void validatesCurrencyAndCostsWithoutCreatingOrders() throws Exception {
        long product = product();
        String prefix = "{\"supplier\":\"Supplier\",\"lines\":[{\"productId\":" + product
            + ",\"quantity\":1,\"unitCost\":";
        createOrder(prefix + "\"1.00\"}]}").andExpect(status().isBadRequest());
        for (String invalid : new String[]{"\"-0.01\"", "\"1.001\"", "\"10000000000.00\""}) {
            createOrder(prefix + invalid + "}],\"costCurrency\":\"USD\"}").andExpect(status().isBadRequest());
        }
        for (String currency : new String[]{"JPY", "ZZZ", "12$", ""}) {
            createOrder(prefix + "\"1.00\"}],\"costCurrency\":\"" + currency + "\"}")
                .andExpect(status().isBadRequest());
        }
        createOrder("{\"supplier\":\"Supplier\",\"costCurrency\":\"USD\",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1,\"unitCost\":\"0\"}]}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.estimatedTotal").value("0.00"));
    }

    @Test
    void draftsPreserveCostsAcrossLegacyEditsAndSnapshotThemAtConversion() throws Exception {
        long supplier = suppliers.saveAndFlush(new Supplier("Cost supplier " + UUID.randomUUID(), null, null, null)).getId();
        long product = product();
        long id = json(postJson(DRAFTS, "{\"supplierId\":" + supplier + ",\"costCurrency\":\"usd\","
            + "\"lines\":[{\"productId\":" + product + ",\"quantity\":null,\"unitCost\":\"2.35\"}]}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.costCurrency").value("USD"))
            .andExpect(jsonPath("$.lines[0].unitCost").value("2.35"))
            .andExpect(jsonPath("$.estimatedTotal").doesNotExist())).get("id").asLong();
        putJson(DRAFTS + "/" + id, "{\"expectedRevision\":0,\"lines\":[{\"productId\":" + product
            + ",\"quantity\":3}]}").andExpect(status().isOk())
            .andExpect(jsonPath("$.costCurrency").value("USD"))
            .andExpect(jsonPath("$.lines[0].unitCost").value("2.35"))
            .andExpect(jsonPath("$.estimatedTotal").value("7.05"));
        putJson(DRAFTS + "/" + id, "{\"expectedRevision\":1,\"costCurrency\":\"EUR\",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":3,\"unitCost\":\"3.20\"}]}").andExpect(status().isBadRequest());
        putJson(DRAFTS + "/" + id, "{\"expectedRevision\":1,\"updateCosts\":true,\"costCurrency\":\"EUR\","
            + "\"lines\":[{\"productId\":" + product + ",\"quantity\":3,\"unitCost\":\"3.20\"}]}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.estimatedTotal").value("9.60"));
        long orderId = json(postJson(DRAFTS + "/" + id + "/convert", "{\"expectedRevision\":2}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.costCurrency").value("EUR"))
            .andExpect(jsonPath("$.lines[0].unitCost").value("3.20"))
            .andExpect(jsonPath("$.estimatedTotal").value("9.60"))).get("id").asLong();
        assertThat(json(postJson(DRAFTS + "/" + id + "/convert", "{\"expectedRevision\":2}")
            .andExpect(status().isOk())).get("id").asLong()).isEqualTo(orderId);
        mvc.perform(get(ORDERS + "/{id}", orderId).header("Authorization", token()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.estimatedTotal").value("9.60"));
    }

    @Test
    void draftCostUpdatesCanExplicitlyClearCurrencyAndCosts() throws Exception {
        long supplier = suppliers.saveAndFlush(new Supplier("Cost supplier " + UUID.randomUUID(), null, null, null)).getId();
        long product = product();
        long id = json(postJson(DRAFTS, "{\"supplierId\":" + supplier + ",\"costCurrency\":\"USD\","
            + "\"lines\":[{\"productId\":" + product + ",\"quantity\":2,\"unitCost\":\"2.50\"}]}")
            .andExpect(status().isCreated())).get("id").asLong();
        putJson(DRAFTS + "/" + id, "{\"expectedRevision\":0,\"updateCosts\":true,\"costCurrency\":null,"
            + "\"lines\":[{\"productId\":" + product + ",\"quantity\":2,\"unitCost\":null}]}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.costCurrency").doesNotExist())
            .andExpect(jsonPath("$.lines[0].unitCost").doesNotExist())
            .andExpect(jsonPath("$.estimatedTotal").doesNotExist());
    }

    @Test
    void suggestsLatestKnownCostOnlyForTheExactSupplierAndSku() throws Exception {
        long supplier = suppliers.saveAndFlush(new Supplier("Suggestion " + UUID.randomUUID(), null, null, null)).getId();
        long otherSupplier = suppliers.saveAndFlush(new Supplier("Other " + UUID.randomUUID(), null, null, null)).getId();
        long product = product();
        long otherProduct = product();
        String lookup = ORDERS + "/cost-suggestion?supplierId=" + supplier + "&productId=" + product;
        mvc.perform(get(lookup).header("Authorization", token())).andExpect(status().isOk())
            .andExpect(jsonPath("$.suggestion").doesNotExist())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"));
        createOrder("{\"supplierId\":" + supplier + ",\"costCurrency\":\"USD\",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1,\"unitCost\":\"1.23\"}]}").andExpect(status().isCreated());
        createOrder("{\"supplierId\":" + otherSupplier + ",\"costCurrency\":\"USD\",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1,\"unitCost\":\"9.99\"}]}").andExpect(status().isCreated());
        createOrder("{\"supplierId\":" + supplier + ",\"costCurrency\":\"USD\",\"lines\":[{\"productId\":"
            + otherProduct + ",\"quantity\":1,\"unitCost\":\"8.88\"}]}").andExpect(status().isCreated());
        long latest = json(createOrder("{\"supplierId\":" + supplier + ",\"costCurrency\":\"EUR\",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1,\"unitCost\":\"0.00\"}]}").andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(post(ORDERS + "/{id}/cancel", latest).header("Authorization", token())).andExpect(status().isOk());
        createOrder("{\"supplierId\":" + supplier + ",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1}]}").andExpect(status().isCreated());
        createOrder("{\"supplier\":\"Suggestion\",\"costCurrency\":\"USD\",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1,\"unitCost\":\"5.00\"}]}").andExpect(status().isCreated());
        mvc.perform(get(lookup).header("Authorization", token())).andExpect(status().isOk())
            .andExpect(jsonPath("$.suggestion.orderId").value(latest))
            .andExpect(jsonPath("$.suggestion.unitCost").value("0.00"))
            .andExpect(jsonPath("$.suggestion.currency").value("EUR"))
            .andExpect(jsonPath("$.suggestion.status").value("CANCELLED"))
            .andExpect(jsonPath("$.suggestion.createdAt").isNotEmpty());
        mvc.perform(get(ORDERS + "/cost-suggestion?supplierId=0&productId=" + product).header("Authorization", token()))
            .andExpect(status().isBadRequest());
        mvc.perform(get(lookup)).andExpect(status().isUnauthorized());
        User customer = new User();
        customer.setEmail("cost-customer-" + UUID.randomUUID() + "@example.com");
        customer.setPasswordHash("unused");
        customer.setRole(Role.CUSTOMER);
        customer = users.saveAndFlush(customer);
        mvc.perform(get(lookup).header("Authorization", "Bearer " + jwt.generateToken(customer)))
            .andExpect(status().isForbidden());
    }

    @Test
    void costHistoryIsPagedPrivateAndScopedToExactSupplierAndSku() throws Exception {
        long supplier = suppliers.saveAndFlush(new Supplier("History " + UUID.randomUUID(), null, null, null)).getId();
        long otherSupplier = suppliers.saveAndFlush(new Supplier("Other " + UUID.randomUUID(), null, null, null)).getId();
        long product = product();
        long otherProduct = product();
        String history = ORDERS + "/cost-history?supplierId=" + supplier + "&productId=" + product;
        mvc.perform(get(history).header("Authorization", token()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        long older = json(createOrder("{\"supplierId\":" + supplier + ",\"costCurrency\":\"USD\",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1,\"unitCost\":\"1.23\"}]}").andExpect(status().isCreated())).get("id").asLong();
        long newer = json(createOrder("{\"supplierId\":" + supplier + ",\"costCurrency\":\"EUR\",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1,\"unitCost\":\"0.00\"}]}").andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(post(ORDERS + "/{id}/cancel", newer).header("Authorization", token())).andExpect(status().isOk());
        createOrder("{\"supplierId\":" + otherSupplier + ",\"costCurrency\":\"USD\",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1,\"unitCost\":\"9.99\"}]}").andExpect(status().isCreated());
        createOrder("{\"supplierId\":" + supplier + ",\"costCurrency\":\"USD\",\"lines\":[{\"productId\":"
            + otherProduct + ",\"quantity\":1,\"unitCost\":\"8.88\"}]}").andExpect(status().isCreated());
        createOrder("{\"supplierId\":" + supplier + ",\"lines\":[{\"productId\":"
            + product + ",\"quantity\":1}]}").andExpect(status().isCreated());

        mvc.perform(get(history + "&page=0&size=1").header("Authorization", token()))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.items[0].orderId").value(newer))
            .andExpect(jsonPath("$.items[0].status").value("CANCELLED"))
            .andExpect(jsonPath("$.items[0].currency").value("EUR"))
            .andExpect(jsonPath("$.items[0].unitCost").value("0.00"))
            .andExpect(jsonPath("$.items[0].createdAt").isNotEmpty());
        mvc.perform(get(history + "&page=1&size=1").header("Authorization", token()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].orderId").value(older))
            .andExpect(jsonPath("$.items[0].currency").value("USD"))
            .andExpect(jsonPath("$.items[0].unitCost").value("1.23"));
        mvc.perform(get(history + "&page=-1").header("Authorization", token())).andExpect(status().isBadRequest());
        mvc.perform(get(history + "&size=101").header("Authorization", token())).andExpect(status().isBadRequest());
        mvc.perform(get(ORDERS + "/cost-history?supplierId=0&productId=" + product).header("Authorization", token()))
            .andExpect(status().isBadRequest());
        mvc.perform(get(history)).andExpect(status().isUnauthorized());
        User customer = new User();
        customer.setEmail("history-customer-" + UUID.randomUUID() + "@example.com");
        customer.setPasswordHash("unused");
        customer.setRole(Role.CUSTOMER);
        customer = users.saveAndFlush(customer);
        mvc.perform(get(history).header("Authorization", "Bearer " + jwt.generateToken(customer)))
            .andExpect(status().isForbidden());
    }

    private long product() {
        Product product = new Product();
        product.setSku("COST-" + UUID.randomUUID());
        product.setName("Cost SKU");
        product.setPrice(BigDecimal.TEN);
        product.setStockQuantity(4);
        return products.saveAndFlush(product).getId();
    }
    private ResultActions createOrder(String body) throws Exception { return postJson(ORDERS, body); }
    private ResultActions postJson(String path, String body) throws Exception {
        return mvc.perform(post(path).header("Authorization", token()).contentType(MediaType.APPLICATION_JSON).content(body));
    }
    private ResultActions putJson(String path, String body) throws Exception {
        return mvc.perform(put(path).header("Authorization", token()).contentType(MediaType.APPLICATION_JSON).content(body));
    }
    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
    private String token() { return "Bearer " + jwt.generateToken(admin); }
}
