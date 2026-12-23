package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.User;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.ProductRepository;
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
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:buy_again_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class BuyAgainIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ProductRepository products;
    @Autowired OrderRepository orders;
    @Autowired JwtService jwt;
    String owner;
    String other;
    Order order;
    Product product;
    Product unavailable;
    OrderItem item;
    OrderItem unavailableItem;

    @BeforeEach
    void setup() {
        User user = user();
        owner = "Bearer " + jwt.generateToken(user);
        other = "Bearer " + jwt.generateToken(user());
        product = product(8, "12.00");
        unavailable = product(0, "4.00");
        unavailable.setParentProduct(product);
        unavailable.setVariantSize("M");
        unavailable.setVariantColor("Blue");
        products.saveAndFlush(unavailable);
        order = new Order();
        order.setUser(user);
        order.setOrderNumber("ORD-" + UUID.randomUUID());
        order.setIdempotencyKey(UUID.randomUUID().toString());
        order.setCurrency("USD");
        item = item(product, 2, "10.00");
        unavailableItem = item(unavailable, 1, "4.00");
        unavailableItem.setVariantSizeSnapshot("M");
        unavailableItem.setVariantColorSnapshot("Blue");
        order.addItem(item);
        order.addItem(unavailableItem);
        orders.saveAndFlush(order);
    }

    @Test
    void previewsCurrentPriceAndStockAndProtectsOwnership() throws Exception {
        mvc.perform(get("/api/cart/buy-again/{id}", order.getId())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/cart/buy-again/{id}", order.getId()).header("Authorization", other))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/cart/buy-again/{id}", order.getId()).header("Authorization", owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$.originalCurrency").value("USD"))
            .andExpect(jsonPath("$.cartVersion").value(0))
            .andExpect(jsonPath("$.items[0].originalPrice").value(10))
            .andExpect(jsonPath("$.items[0].currentPrice").value(12))
            .andExpect(jsonPath("$.items[0].quantity").value(2))
            .andExpect(jsonPath("$.items[0].available").value(true))
            .andExpect(jsonPath("$.items[1].size").value("M"))
            .andExpect(jsonPath("$.items[1].color").value("Blue"))
            .andExpect(jsonPath("$.items[1].available").value(false));
    }

    @Test
    void rejectsPriceOrStockChangesAfterPreview() throws Exception {
        product.setPrice(new BigDecimal("14.00"));
        products.saveAndFlush(product);
        submit(owner, 0, selection(item.getId(), "12.00")).andExpect(status().isConflict());
        product.setStockQuantity(1);
        products.saveAndFlush(product);
        submit(owner, 0, selection(item.getId(), "14.00")).andExpect(status().isConflict());
        mvc.perform(get("/api/cart").header("Authorization", owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void addsSelectedItemsAndRejectsDuplicateOrStaleRequests() throws Exception {
        String selection = selection(item.getId(), "12.00");
        submit(other, 0, selection).andExpect(status().isForbidden());
        submit(owner, 0, selection).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].quantity").value(2))
            .andExpect(jsonPath("$.items[0].unitPrice").value(12));
        submit(owner, 0, selection).andExpect(status().isConflict());
        mvc.perform(get("/api/cart/buy-again/{id}", order.getId()).header("Authorization", owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].inCart").value(2));
        submit(owner, 1, selection(item.getId(), "11.00")).andExpect(status().isConflict());
        submit(owner, 1, selection + "," + selection(unavailableItem.getId(), "4.00"))
            .andExpect(status().isConflict());
        mvc.perform(get("/api/cart").header("Authorization", owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].quantity").value(2))
            .andExpect(jsonPath("$.items.length()").value(1));
        submit(owner, 1, selection + "," + selection).andExpect(status().isBadRequest());
        submit(owner, 1, selection(999999L, "12.00")).andExpect(status().isBadRequest());
        assertThat(users.findByEmailIgnoreCase(jwt.parseClaims(owner.substring(7)).getSubject()).orElseThrow().getCartVersion())
            .isEqualTo(1);
    }

    private org.springframework.test.web.servlet.ResultActions submit(String token, int version, String items)
        throws Exception {
        return mvc.perform(post("/api/cart/buy-again/{id}", order.getId()).header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"cartVersion\":" + version + ",\"items\":[" + items + "]}"));
    }

    private String selection(long id, String price) {
        return "{\"orderItemId\":" + id + ",\"currentPrice\":" + price + "}";
    }

    private User user() {
        User user = new User();
        user.setEmail("buy-again-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        return users.saveAndFlush(user);
    }

    private Product product(int stock, String price) {
        Product product = new Product();
        product.setSku("SKU-" + UUID.randomUUID());
        product.setName("Test");
        product.setPrice(new BigDecimal(price));
        product.setStockQuantity(stock);
        return products.saveAndFlush(product);
    }

    private OrderItem item(Product product, int quantity, String price) {
        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setProductNameSnapshot("Original");
        item.setSkuSnapshot(product.getSku());
        item.setQuantity(quantity);
        item.setUnitPriceSnapshot(new BigDecimal(price));
        item.setLineTotal(new BigDecimal(price).multiply(BigDecimal.valueOf(quantity)));
        return item;
    }
}
