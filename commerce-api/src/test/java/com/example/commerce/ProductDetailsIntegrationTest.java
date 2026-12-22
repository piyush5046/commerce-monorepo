package com.example.commerce;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:product_details_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class ProductDetailsIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository users;
    @Autowired JwtService jwtService;

    @Test
    void managesDetailsAndPreservesThemForOlderUpdateClients() throws Exception {
        String adminToken = adminToken();
        String initial = """
            {"sku":"DETAIL-1","name":"Chair","price":20,"stockQuantity":3,
             "description":"Comfortable chair","imageUrl":"https://example.com/chair.png"}
            """;
        var result = mockMvc.perform(post("/api/products")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(initial))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.description").value("Comfortable chair"))
            .andExpect(jsonPath("$.imageUrl").value("https://example.com/chair.png"))
            .andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(get("/api/products/{id}", id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.description").value("Comfortable chair"))
            .andExpect(jsonPath("$.imageUrl").value("https://example.com/chair.png"));
        mockMvc.perform(get("/api/products/search").param("q", "DETAIL-1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.products[0].description").value("Comfortable chair"));

        String legacy = """
            {"sku":"DETAIL-1","name":"Updated chair","price":21,"stockQuantity":2}
            """;
        mockMvc.perform(put("/api/products/{id}", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(legacy))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.description").value("Comfortable chair"))
            .andExpect(jsonPath("$.imageUrl").value("https://example.com/chair.png"));

        String cleared = """
            {"sku":"DETAIL-1","name":"Updated chair","price":21,"stockQuantity":2,
             "description":"","imageUrl":""}
            """;
        mockMvc.perform(put("/api/products/{id}", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(cleared))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.description").isEmpty())
            .andExpect(jsonPath("$.imageUrl").isEmpty());
    }

    @Test
    void forwardsProductLinksToAngularForAnonymousVisitors() throws Exception {
        mockMvc.perform(get("/products/123"))
            .andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void rejectsUnsafeImageUrlsAndOversizedDescriptions() throws Exception {
        String adminToken = adminToken();
        mockMvc.perform(post("/api/products")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"sku":"BAD-URL","name":"Chair","price":20,"stockQuantity":3,
                     "imageUrl":"javascript:alert(1)"}
                    """))
            .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/products")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"sku":"LONG-DESC","name":"Chair","price":20,"stockQuantity":3,
                     "description":"%s"}
                    """.formatted("x".repeat(5001))))
            .andExpect(status().isBadRequest());
    }

    private String adminToken() {
        User admin = new User();
        admin.setEmail("product-admin-" + UUID.randomUUID() + "@example.com");
        admin.setPasswordHash("unused");
        admin.setRole(Role.ADMIN);
        return jwtService.generateToken(users.saveAndFlush(admin));
    }
}
