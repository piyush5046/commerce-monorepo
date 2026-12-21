package com.example.commerce;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.dto.AuthResponseDTO;
import com.example.commerce.dto.RegisterRequestDTO;
import com.example.commerce.entity.Product;
import com.example.commerce.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:shipping_address_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class ShippingAddressIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ProductRepository productRepository;

    @Test
    void shouldManageDefaultsAndKeepOrderShippingAddressAsSnapshot() throws Exception {
        AuthResponseDTO customer = registerUser();
        AuthResponseDTO otherCustomer = registerUser();
        long homeId = createAddress(customer, "Home", "123 Main Street");
        long workId = createAddress(customer, "Work", "500 Office Road");

        mockMvc.perform(get("/api/addresses")
                .header("Authorization", bearer(customer)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(homeId))
            .andExpect(jsonPath("$[0].defaultAddress").value(true))
            .andExpect(jsonPath("$[1].defaultAddress").value(false));

        mockMvc.perform(patch("/api/addresses/{id}/default", workId)
                .header("Authorization", bearer(customer)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.defaultAddress").value(true));

        mockMvc.perform(get("/api/addresses")
                .header("Authorization", bearer(customer)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(workId))
            .andExpect(jsonPath("$[0].defaultAddress").value(true))
            .andExpect(jsonPath("$[1].defaultAddress").value(false));

        mockMvc.perform(get("/api/addresses")
                .header("Authorization", bearer(otherCustomer)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isEmpty());

        Product product = new Product();
        product.setSku("SHIP-SKU-" + UUID.randomUUID());
        product.setName("Shipping Snapshot Item");
        product.setPrice(new BigDecimal("12.50"));
        product.setStockQuantity(5);
        product = productRepository.saveAndFlush(product);

        long orderId = createOrder(customer, homeId, product.getId());

        mockMvc.perform(put("/api/addresses/{id}", homeId)
                .header("Authorization", bearer(customer))
                .contentType(MediaType.APPLICATION_JSON)
                .content(addressJson("Home", "999 Changed Avenue", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.addressLine1").value("999 Changed Avenue"));

        mockMvc.perform(get("/api/orders/{id}", orderId)
                .header("Authorization", bearer(customer)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.shippingAddress.label").value("Home"))
            .andExpect(jsonPath("$.shippingAddress.addressLine1").value("123 Main Street"))
            .andExpect(jsonPath("$.shippingAddress.recipientName").value("Taylor Customer"));

        mockMvc.perform(patch("/api/addresses/{id}/default", homeId)
                .header("Authorization", bearer(otherCustomer)))
            .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/addresses/{id}", workId)
                .header("Authorization", bearer(customer)))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/addresses")
                .header("Authorization", bearer(customer)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].defaultAddress").value(true));
    }

    private long createOrder(AuthResponseDTO customer, long addressId, Long productId) throws Exception {
        String body = """
            {
              "items":[{"productId":%d,"quantity":1}],
              "shippingAddressId":%d
            }
            """.formatted(productId, addressId);
        MvcResult result = mockMvc.perform(post("/api/orders")
                .header("Authorization", bearer(customer))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private long createAddress(AuthResponseDTO customer, String label, String line1) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/addresses")
                .header("Authorization", bearer(customer))
                .contentType(MediaType.APPLICATION_JSON)
                .content(addressJson(label, line1, false)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String addressJson(String label, String line1, boolean defaultAddress) {
        return """
            {
              "label":"%s",
              "recipientName":"Taylor Customer",
              "phone":"555-0100",
              "addressLine1":"%s",
              "city":"Springfield",
              "region":"CA",
              "postalCode":"90210",
              "country":"US",
              "defaultAddress":%s
            }
            """.formatted(label, line1, defaultAddress);
    }

    private AuthResponseDTO registerUser() throws Exception {
        RegisterRequestDTO request = new RegisterRequestDTO(
            "shipping-" + UUID.randomUUID() + "@example.com",
            "Password123!"
        );
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponseDTO.class);
    }

    private String bearer(AuthResponseDTO customer) {
        return "Bearer " + customer.token();
    }
}
