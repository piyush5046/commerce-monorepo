package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:order_search_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class OrderSearchIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;

    String customerToken;
    String otherToken;
    String adminToken;
    String orderPrefix;
    Order beta;
    Order gamma;

    @BeforeEach
    void setUp() {
        orderPrefix = "SEARCH-" + UUID.randomUUID().toString().substring(0, 24) + "-";
        User customer = user(Role.CUSTOMER);
        User other = user(Role.CUSTOMER);
        customerToken = token(customer);
        otherToken = token(other);
        adminToken = token(user(Role.ADMIN));
        Order alpha = order(customer, orderPrefix + "ALPHA", OrderStatus.CONFIRMED, "2026-01-01T00:00:00Z");
        payment(alpha, PaymentStatus.FAILED, "2026-01-02T00:00:00Z");
        payment(alpha, PaymentStatus.SUCCEEDED, "2026-01-02T00:00:00Z");
        beta = order(customer, orderPrefix + "BETA", OrderStatus.SHIPPED, "2026-01-31T23:59:59Z");
        gamma = order(customer, orderPrefix + "GAMMA", OrderStatus.SHIPPED, "2026-01-31T23:59:59Z");
        order(customer, orderPrefix + "PERC%_!", OrderStatus.CANCELLED, "2026-02-01T00:00:00Z");
        Order secret = order(other, orderPrefix + "SECRET", OrderStatus.SHIPPED, "2026-01-15T00:00:00Z");
        payment(secret, PaymentStatus.REFUNDED, "2026-01-18T00:00:00Z");
        payment(secret, PaymentStatus.FAILED, "2026-01-16T00:00:00Z");
    }

    @Test
    void scopesResultsAndUsesStablePagination() throws Exception {
        long existingOrders = orders.count();
        order(user(Role.CUSTOMER), "OTHER-" + UUID.randomUUID().toString().substring(0, 24),
            OrderStatus.CANCELLED, "2026-01-15T00:00:00Z");
        mockMvc.perform(get("/api/orders/search")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken).param("size", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(4))
            .andExpect(jsonPath("$.totalPages").value(4))
            .andExpect(jsonPath("$.orders[0].orderNumber").value(orderPrefix + "PERC%_!"));
        mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken)
                .param("page", "1").param("size", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.orders[0].id").value(gamma.getId()));
        mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken)
                .param("page", "2").param("size", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.orders[0].id").value(beta.getId()));
        mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken)
                .param("page", "99").param("size", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.orders.length()").value(0))
            .andExpect(jsonPath("$.totalElements").value(4));
        mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken).param("q", "secret"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/orders/search").header("Authorization", otherToken))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/api/orders/search").header("Authorization", adminToken))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(existingOrders + 1));
        mockMvc.perform(get("/api/orders/search").header("Authorization", adminToken).param("q", orderPrefix))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(5));
        mockMvc.perform(get("/api/orders").header("Authorization", customerToken))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4));
    }

    @Test
    void combinesLiteralNumberStatusPaymentAndUtcDateFilters() throws Exception {
        mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken).param("q", "perc%_!"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.orders[0].orderNumber").value(orderPrefix + "PERC%_!"));
        mockMvc.perform(get("/api/orders/search").header("Authorization", adminToken)
                .param("q", orderPrefix).param("status", "SHIPPED").param("paymentStatus", "NOT_PAID")
                .param("from", "2026-01-31").param("to", "2026-01-31"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken)
                .param("paymentStatus", "SUCCEEDED").param("from", "2026-01-01").param("to", "2026-01-01"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.orders[0].paymentStatus").value("SUCCEEDED"));
        mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken).param("paymentStatus", "FAILED"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/orders/search").header("Authorization", adminToken)
                .param("q", orderPrefix).param("paymentStatus", "REFUNDED"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.orders[0].orderNumber").value(orderPrefix + "SECRET"));
    }

    @Test
    void rejectsInvalidFiltersAndPagination() throws Exception {
        for (String[] param : new String[][] {
            {"status", "MISSING"}, {"paymentStatus", "NOT-A-STATUS"}, {"from", "2026-02-30"},
            {"to", "0000-01-01"}, {"page", "-1"}, {"page", "2147483647"}, {"size", "101"},
            {"q", "x".repeat(41)}
        }) {
            mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken).param(param[0], param[1]))
                .andExpect(status().isBadRequest());
        }
        mockMvc.perform(get("/api/orders/search").header("Authorization", customerToken)
                .param("from", "2026-02-01").param("to", "2026-01-01"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void exportsOnlyForAdminsWithTheSameValidatedFiltersAndLatestPayment() throws Exception {
        mockMvc.perform(get("/api/admin/orders/export")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/orders/export").header("Authorization", customerToken))
            .andExpect(status().isForbidden());
        for (String[] param : new String[][] {
            {"status", "MISSING"}, {"paymentStatus", "WRONG"}, {"from", "2026-02-30"},
            {"to", "0000-01-01"}, {"q", "x".repeat(41)}
        }) {
            mockMvc.perform(get("/api/admin/orders/export").header("Authorization", adminToken)
                .param(param[0], param[1])).andExpect(status().isBadRequest());
        }
        mockMvc.perform(get("/api/admin/orders/export").header("Authorization", adminToken)
            .param("from", "2026-02-01").param("to", "2026-01-01")).andExpect(status().isBadRequest());

        MvcResult result = mockMvc.perform(get("/api/admin/orders/export").header("Authorization", adminToken)
                .param("q", orderPrefix).param("status", "SHIPPED").param("paymentStatus", "NOT_PAID")
                .param("from", "2026-01-31").param("to", "2026-01-31"))
            .andExpect(status().isOk()).andReturn();
        assertThat(result.getResponse().getContentType()).startsWith("text/csv");
        assertThat(result.getResponse().getHeader("Content-Disposition")).contains("orders.csv");
        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        String csv = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains(orderPrefix + "BETA", orderPrefix + "GAMMA", "\"2026-01-31T23:59:59Z\"",
                "\"NOT_PAID\",\"USD\"")
            .doesNotContain(orderPrefix + "ALPHA", orderPrefix + "SECRET", "idempotency", "provider", "@example.com");
        assertThat(csv).containsPattern("\"NOT_PAID\",\"USD\",0(?:\\.00)?,0(?:\\.00)?,0(?:\\.00)?,0(?:\\.00)?,10(?:\\.00)?");
        assertThat(csv.indexOf(orderPrefix + "GAMMA")).isLessThan(csv.indexOf(orderPrefix + "BETA"));

        String refunded = mockMvc.perform(get("/api/admin/orders/export").header("Authorization", adminToken)
                .param("q", orderPrefix).param("paymentStatus", "REFUNDED"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(refunded).contains(orderPrefix + "SECRET", "\"REFUNDED\"").doesNotContain(orderPrefix + "ALPHA");
        String failed = mockMvc.perform(get("/api/admin/orders/export").header("Authorization", adminToken)
                .param("q", orderPrefix).param("paymentStatus", "FAILED"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(failed).doesNotContain(orderPrefix + "ALPHA", orderPrefix + "SECRET");
    }

    @Test
    void quotesAndNeutralizesAnOrderNumberWithoutExposingItsIdempotencyKey() throws Exception {
        String prefix = "=CSV-" + UUID.randomUUID().toString().substring(0, 8);
        Order unsafe = order(beta.getUser(), prefix + ",\"quoted\"\nnext", OrderStatus.PENDING,
            "2026-01-01T00:00:00Z");
        String key = unsafe.getIdempotencyKey();
        String csv = mockMvc.perform(get("/api/admin/orders/export").header("Authorization", adminToken)
                .param("q", prefix))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("\"'" + prefix + ",\"\"quoted\"\"\nnext\"").doesNotContain(key);
    }

    @Test
    void exportsAllMatchingBatchesAndLabelsUnknownCurrency() throws Exception {
        User customer = beta.getUser();
        for (int i = 0; i < 205; i++) {
            Order created = order(customer, orderPrefix + "B" + i, OrderStatus.PENDING, "2026-03-01T00:00:00Z");
            if (i == 0) {
                created.setCurrency(null);
                orders.saveAndFlush(created);
            }
        }
        String csv = mockMvc.perform(get("/api/admin/orders/export").header("Authorization", adminToken)
                .param("q", orderPrefix + "B").param("status", "PENDING"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv.lines()).hasSize(206);
        assertThat(csv).contains(orderPrefix + "B0", orderPrefix + "B204", "\"UNKNOWN\"");
        assertThat(csv.indexOf(orderPrefix + "B204")).isLessThan(csv.indexOf(orderPrefix + "B0"));
    }

    private User user(Role role) {
        User user = new User();
        user.setEmail("search-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private String token(User user) { return "Bearer " + jwt.generateToken(user); }

    private Order order(User user, String number, OrderStatus status, String created) {
        Order order = new Order();
        order.setUser(user);
        order.setOrderNumber(number);
        order.setIdempotencyKey(UUID.randomUUID().toString());
        order.setStatus(status);
        order.setCurrency("USD");
        order.setTotalAmount(BigDecimal.TEN);
        ReflectionTestUtils.setField(order, "createdAt", Instant.parse(created));
        orders.saveAndFlush(order);
        return order;
    }

    private void payment(Order order, PaymentStatus status, String created) {
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(BigDecimal.TEN);
        payment.setPaymentMethod("STRIPE");
        payment.setProviderReference(UUID.randomUUID().toString());
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        payment.setStatus(status);
        ReflectionTestUtils.setField(payment, "createdAt", Instant.parse(created));
        payments.saveAndFlush(payment);
    }
}
