package com.example.commerce;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
    "spring.datasource.url=jdbc:h2:mem:category_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class CategoryIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired JwtService jwtService;

    @Test
    void createsAssignsFiltersAndClearsCategoriesWhilePreservingLegacyUpdates() throws Exception {
        String admin = token(Role.ADMIN);
        var createdCategory = mockMvc.perform(post("/api/categories")
                .header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\" Furniture \"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Furniture")).andReturn();
        long categoryId = mapper.readTree(createdCategory.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(get("/api/categories"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Furniture"));
        mockMvc.perform(get("/api/categories/{id}", categoryId)).andExpect(status().isOk());

        String assigned = """
            {"sku":"CAT-CHAIR","name":"Chair","price":20,"stockQuantity":3,"categoryId":%d}
            """.formatted(categoryId);
        var product = mockMvc.perform(post("/api/products")
                .header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON).content(assigned))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.category.name").value("Furniture")).andReturn();
        long productId = mapper.readTree(product.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(post("/api/products")
                .header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"CAT-OTHER\",\"name\":\"Chair\",\"price\":10,\"stockQuantity\":3}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.category").isEmpty());

        mockMvc.perform(get("/api/products/search").param("categoryId", Long.toString(categoryId))
                .param("q", "chair").param("minPrice", "15").param("inStock", "true"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.products[0].category.name").value("Furniture"));
        mockMvc.perform(get("/api/products/{id}", productId))
            .andExpect(status().isOk()).andExpect(jsonPath("$.category.id").value(categoryId));

        String legacy = "{\"sku\":\"CAT-CHAIR\",\"name\":\"Chair\",\"price\":21,\"stockQuantity\":3}";
        mockMvc.perform(put("/api/products/{id}", productId).header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(legacy))
            .andExpect(status().isOk()).andExpect(jsonPath("$.category.id").value(categoryId));
        String conflicting = """
            {"sku":"CAT-CHAIR","name":"Chair","price":21,"stockQuantity":3,"categoryId":%d,"clearCategory":true}
            """.formatted(categoryId);
        mockMvc.perform(put("/api/products/{id}", productId).header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(conflicting))
            .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/products/{id}", productId).header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"CAT-CHAIR\",\"name\":\"Chair\",\"price\":21,\"stockQuantity\":3,\"clearCategory\":true}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.category").isEmpty());
        mockMvc.perform(get("/api/products/search").param("categoryId", Long.toString(categoryId)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        var secondCategory = mockMvc.perform(post("/api/categories")
                .header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Office\"}"))
            .andExpect(status().isCreated()).andReturn();
        long secondId = mapper.readTree(secondCategory.getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(put("/api/products/{id}", productId).header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"sku":"CAT-CHAIR","name":"Chair","price":21,"stockQuantity":3,"categoryId":%d}
                    """.formatted(secondId)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.category.name").value("Office"));
        mockMvc.perform(get("/api/products/search").param("categoryId", Long.toString(secondId)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void validatesCategoryNamesPermissionsAndReferences() throws Exception {
        String admin = token(Role.ADMIN);
        String customer = token(Role.CUSTOMER);
        mockMvc.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Books\"}"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(customer))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Books\"}"))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Books\"}"))
            .andExpect(status().isCreated());
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" books \"}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Category name already exists"));
        mockMvc.perform(post("/api/categories").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  \"}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/products").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"BAD-CAT\",\"name\":\"Book\",\"price\":10,\"stockQuantity\":1,\"categoryId\":999999}"))
            .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products/search").param("categoryId", "-1"))
            .andExpect(status().isBadRequest());
    }

    private String token(Role role) {
        User user = new User();
        user.setEmail("category-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return jwtService.generateToken(users.saveAndFlush(user));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
