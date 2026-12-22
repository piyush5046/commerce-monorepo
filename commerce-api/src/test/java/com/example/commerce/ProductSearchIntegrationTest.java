package com.example.commerce;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Product;
import com.example.commerce.repository.ProductRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:product_search_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class ProductSearchIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired ProductRepository products;

    @BeforeEach
    void setUp() {
        product("MOUSE-ONE", "Alpha Mouse", "10.00", 3);
        product("MOUSE-TWO", "Beta Mouse", "20.00", 0);
        product("KB-ONE", "Gamma Keyboard", "20.00", 1);
        product("KB-TWO", "Gamma Keyboard", "30.00", 2);
        product("SPECIAL", "100% Mouse", "5.00", 1);
    }

    @Test
    void searchesNameOrSkuWithLiteralWildcardsAndCombinesFilters() throws Exception {
        mockMvc.perform(get("/api/products/search")
                .param("q", "mOuSe")
                .param("minPrice", "10.00")
                .param("maxPrice", "20.00")
                .param("inStock", "true"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.products[0].sku").value("MOUSE-ONE"));

        mockMvc.perform(get("/api/products/search").param("q", "kb-one"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.products[0].name").value("Gamma Keyboard"));

        mockMvc.perform(get("/api/products/search").param("q", "%"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.products[0].sku").value("SPECIAL"));

        mockMvc.perform(get("/api/products/search").param("q", "_"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/products/search").param("q", "not present"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(0))
            .andExpect(jsonPath("$.products").isEmpty());
    }

    @Test
    void sortsAndPaginatesWithStableTiesAndKeepsLegacyList() throws Exception {
        mockMvc.perform(get("/api/products/search")
                .param("sort", "price_desc").param("page", "0").param("size", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(5))
            .andExpect(jsonPath("$.totalPages").value(3))
            .andExpect(jsonPath("$.products[0].sku").value("KB-TWO"))
            .andExpect(jsonPath("$.products[1].sku").value("MOUSE-TWO"));
        mockMvc.perform(get("/api/products/search")
                .param("sort", "price_desc").param("page", "1").param("size", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page").value(1))
            .andExpect(jsonPath("$.products[0].sku").value("KB-ONE"))
            .andExpect(jsonPath("$.products[1].sku").value("MOUSE-ONE"));
        mockMvc.perform(get("/api/products")).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void rejectsInvalidSearchParameters() throws Exception {
        mockMvc.perform(get("/api/products/search").param("size", "101"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products/search").param("page", "-1"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products/search").param("minPrice", "30").param("maxPrice", "10"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products/search").param("sort", "sku"))
            .andExpect(status().isBadRequest());
    }

    private void product(String sku, String name, String price, int stock) {
        Product product = new Product();
        product.setSku(sku);
        product.setName(name);
        product.setPrice(new BigDecimal(price));
        product.setStockQuantity(stock);
        products.saveAndFlush(product);
    }
}
