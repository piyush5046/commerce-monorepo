package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.ProductRequestDTO;
import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.CouponRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.ProductService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
    "app.payment.provider=mock",
    "spring.datasource.url=jdbc:h2:mem:coupons_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class CouponIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper objectMapper;
    @Autowired private ProductService productService;
    @Autowired private CouponRepository couponRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtService jwtService;

    @Test
    void shouldPreviewCouponAndSnapshotItsDiscountOnIdempotentCheckout() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        String adminToken = createAdminToken();
        ProductResponseDTO product = createProduct("10.00");
        long addressId = createAddress(customer);
        addToCart(customer, product.id(), 2);

        mockMvc.perform(post("/api/admin/coupons")
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"save10","type":"PERCENTAGE","value":10,"maxRedemptions":1}
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.code").value("SAVE10"));

        mockMvc.perform(get("/api/admin/coupons").header("Authorization", bearer(customer.token())))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/cart/coupon/preview")
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":" save10 "}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.subtotal").value(20.00))
            .andExpect(jsonPath("$.discountAmount").value(2.00))
            .andExpect(jsonPath("$.totalAmount").value(18.00));

        String key = UUID.randomUUID().toString();
        String checkoutBody = "{\"shippingAddressId\":" + addressId + ",\"couponCode\":\"SAVE10\"}";
        mockMvc.perform(post("/api/cart/checkout/quote")
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(checkoutBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.subtotalAmount").value(20.00))
            .andExpect(jsonPath("$.discountAmount").value(2.00))
            .andExpect(jsonPath("$.totalAmount").value(18.00));
        assertThat(couponRepository.findByCodeIgnoreCase("SAVE10").orElseThrow().getRedemptionCount())
            .isZero();

        MvcResult result = mockMvc.perform(post("/api/cart/checkout")
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(checkoutBody))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.subtotalAmount").value(20.00))
            .andExpect(jsonPath("$.discountAmount").value(2.00))
            .andExpect(jsonPath("$.couponCode").value("SAVE10"))
            .andExpect(jsonPath("$.totalAmount").value(18.00))
            .andReturn();

        String orderNumber = objectMapper.readTree(result.getResponse().getContentAsString())
            .get("orderNumber").asString();
        mockMvc.perform(post("/api/cart/checkout")
                .header("Authorization", bearer(customer.token()))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(checkoutBody))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.orderNumber").value(orderNumber));

        assertThat(couponRepository.findByCodeIgnoreCase("SAVE10").orElseThrow().getRedemptionCount())
            .isEqualTo(1);
    }

    @Test
    void shouldCapFixedDiscountAndRejectCouponsAtTheirRedemptionLimit() throws Exception {
        AuthResponseDTO firstCustomer = registerCustomer();
        AuthResponseDTO secondCustomer = registerCustomer();
        String adminToken = createAdminToken();
        ProductResponseDTO product = createProduct("10.00");
        long firstAddress = createAddress(firstCustomer);
        long secondAddress = createAddress(secondCustomer);

        mockMvc.perform(post("/api/admin/coupons")
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"FIXED40","type":"FIXED_AMOUNT","value":40,"maxRedemptions":1}
                    """))
            .andExpect(status().isCreated());

        addToCart(firstCustomer, product.id(), 1);
        mockMvc.perform(post("/api/cart/coupon/preview")
                .header("Authorization", bearer(firstCustomer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"FIXED40"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.discountAmount").value(10.00))
            .andExpect(jsonPath("$.totalAmount").value(0.00));

        mockMvc.perform(post("/api/cart/checkout")
                .header("Authorization", bearer(firstCustomer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingAddressId\":" + firstAddress + ",\"couponCode\":\"FIXED40\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.totalAmount").value(0.00));

        addToCart(secondCustomer, product.id(), 1);
        mockMvc.perform(post("/api/cart/coupon/preview")
                .header("Authorization", bearer(secondCustomer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"FIXED40"}
                    """))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/cart/checkout")
                .header("Authorization", bearer(secondCustomer.token()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"shippingAddressId\":" + secondAddress + ",\"couponCode\":\"FIXED40\"}"))
            .andExpect(status().isBadRequest());

        assertThat(productService.getProductById(product.id()).stockQuantity()).isEqualTo(4);
        assertThat(couponRepository.findByCodeIgnoreCase("FIXED40").orElseThrow().getRedemptionCount())
            .isEqualTo(1);
    }

    @Test
    void shouldRequireAdminForCouponCreationAndValidateCouponValues() throws Exception {
        AuthResponseDTO customer = registerCustomer();
        String adminToken = createAdminToken();
        mockMvc.perform(post("/api/admin/coupons")
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"TOO-MUCH","type":"PERCENTAGE","value":101}
                    """))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/coupons")
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"TOO-MUCH","type":"PERCENTAGE","value":101}
                    """))
            .andExpect(status().isBadRequest());

        ProductResponseDTO product = createProduct("10.00");
        addToCart(customer, product.id(), 1);
        String expiration = Instant.now().plusSeconds(3600).toString();
        MvcResult created = mockMvc.perform(post("/api/admin/coupons")
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"EXPIRING","type":"PERCENTAGE","value":10,"expiresAt":"%s"}
                    """.formatted(expiration)))
            .andExpect(status().isCreated())
            .andReturn();
        long couponId = objectMapper.readTree(created.getResponse().getContentAsString())
            .get("id").asLong();

        mockMvc.perform(post("/api/cart/coupon/preview")
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"EXPIRING"}
                    """))
            .andExpect(status().isOk());

        mockMvc.perform(patch("/api/admin/coupons/{id}/active", couponId)
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"active":false}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(post("/api/cart/coupon/preview")
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"EXPIRING"}
                    """))
            .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/admin/coupons/{id}/active", couponId)
                .header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"active":true}
                    """))
            .andExpect(status().isOk());
        var coupon = couponRepository.findById(couponId).orElseThrow();
        coupon.setExpiresAt(Instant.now().minusSeconds(1));
        couponRepository.saveAndFlush(coupon);

        mockMvc.perform(post("/api/cart/coupon/preview")
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"code":"EXPIRING"}
                    """))
            .andExpect(status().isBadRequest());
    }

    private ProductResponseDTO createProduct(String price) {
        return productService.createProduct(new ProductRequestDTO(
            "COUPON-" + UUID.randomUUID(),
            "Coupon test item",
            new BigDecimal(price),
            5
        ));
    }

    private void addToCart(AuthResponseDTO customer, Long productId, int quantity) throws Exception {
        mockMvc.perform(post("/api/cart/items/{productId}", productId)
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":" + quantity + "}"))
            .andExpect(status().isOk());
    }

    private AuthResponseDTO registerCustomer() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO(
            "coupon-" + UUID.randomUUID() + "@example.com",
            "Password123!"
        );
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponseDTO.class);
    }

    private long createAddress(AuthResponseDTO customer) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/addresses")
                .header("Authorization", bearer(customer.token()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "label":"Home",
                      "recipientName":"Taylor Customer",
                      "phone":"555-0100",
                      "addressLine1":"123 Main Street",
                      "city":"Springfield",
                      "region":"CA",
                      "postalCode":"90210",
                      "country":"US",
                      "defaultAddress":true
                    }
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String createAdminToken() {
        User admin = new User();
        admin.setEmail("coupon-admin-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("test-password-hash");
        admin.setRole(Role.ADMIN);
        return jwtService.generateToken(userRepository.saveAndFlush(admin));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
