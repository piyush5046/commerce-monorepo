package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.Category;
import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderItem;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import com.example.commerce.entity.Product;
import com.example.commerce.entity.ProductReview;
import com.example.commerce.entity.ProductReviewStatus;
import com.example.commerce.entity.User;
import com.example.commerce.repository.CategoryRepository;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.PaymentRepository;
import com.example.commerce.repository.ProductRepository;
import com.example.commerce.repository.ProductReviewRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:recommendations_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class RecommendationIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired ProductRepository products;
    @Autowired CategoryRepository categories;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired ProductReviewRepository reviews;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;

    @Test
    void personalizesFromOwnOrdersAndWishlistAndExcludesPurchasedFamilies() throws Exception {
        Category books = category("Books");
        Category furniture = category("Furniture");
        User alice = user();
        User bob = user();
        Product purchased = product("Purchased", books, 3);
        Product purchasedOption = variant(purchased, 2);
        Product book = product("Book recommendation", books, 0);
        variant(book, 2);
        Product wishlist = product("Saved furniture", furniture, 2);
        Product unavailable = product("Unavailable", books, 0);
        order(alice, OrderStatus.CONFIRMED, purchasedOption);
        order(bob, OrderStatus.DELIVERED, wishlist);
        mvc.perform(post("/api/wishlist/{id}", wishlist.getId()).header("Authorization", bearer(alice)))
            .andExpect(status().isOk());
        mvc.perform(post("/api/wishlist/{id}", purchased.getId()).header("Authorization", bearer(bob)))
            .andExpect(status().isOk());

        JsonNode personalized = response("/api/recommendations", alice);
        assertThat(personalized.get("source").asString()).isEqualTo("PERSONALIZED");
        assertThat(ids(personalized).subList(0, 2)).containsExactly(book.getId(), wishlist.getId());
        assertThat(ids(personalized)).doesNotContain(purchased.getId(), purchasedOption.getId(), unavailable.getId());
        assertThat(personalized.get("products").get(0).get("totalStock").asInt()).isEqualTo(2);

        JsonNode other = response("/api/recommendations", bob);
        assertThat(ids(other)).doesNotContain(wishlist.getId());
        assertThat(ids(other)).contains(purchased.getId());
        JsonNode guest = response("/api/recommendations", null);
        assertThat(guest.get("source").asString()).isEqualTo("POPULAR");
        assertThat(ids(guest)).doesNotContain(unavailable.getId());
        assertThat(ids(guest)).hasSizeLessThanOrEqualTo(4);
    }

    @Test
    void togetherCountsDistinctEligibleOrdersAndNormalizesVariants() throws Exception {
        User buyer = user();
        Product source = product("Source", null, 2);
        Product option = variant(source, 2);
        Product related = product("Together", null, 2);
        Product once = product("Only once", null, 2);
        Product unavailable = product("Unavailable", null, 0);
        order(buyer, OrderStatus.DELIVERED, option, related, once, unavailable);
        order(buyer, OrderStatus.CONFIRMED, source, related, unavailable);
        order(buyer, OrderStatus.CANCELLED, source, once);
        order(buyer, OrderStatus.PENDING, source, once);

        JsonNode result = together(null, option.getId());
        assertThat(result.get("source").asString()).isEqualTo("TOGETHER");
        assertThat(ids(result)).containsExactly(related.getId());
        assertThat(ids(result)).doesNotContain(source.getId(), unavailable.getId(), once.getId());

        String multiple = mvc.perform(get("/api/recommendations/together")
                .param("productId", Long.toString(source.getId()), Long.toString(related.getId())))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(ids(mapper.readTree(multiple))).doesNotContain(source.getId(), related.getId());

        JsonNode own = together(buyer, source.getId());
        assertThat(own.get("source").asString()).isEqualTo("POPULAR");
        assertThat(ids(own)).doesNotContain(related.getId(), source.getId());
    }

    @Test
    void coldStartUsesApprovedRatingsAndRejectsBadInputs() throws Exception {
        User reviewer = user();
        User shopper = user();
        Category category = category("Reviews");
        Product first = product("Unrated", category, 1);
        Product rated = product("Rated", category, 1);
        Product hidden = product("Hidden review", category, 1);
        Order order = order(reviewer, OrderStatus.DELIVERED, rated, hidden);
        review(order.getItems().get(0), ProductReviewStatus.APPROVED);
        review(order.getItems().get(1), ProductReviewStatus.HIDDEN);
        mvc.perform(post("/api/wishlist/{id}", first.getId()).header("Authorization", bearer(shopper)))
            .andExpect(status().isOk());

        JsonNode personalized = response("/api/recommendations", shopper);
        assertThat(ids(personalized).subList(0, 3)).containsExactly(rated.getId(), first.getId(), hidden.getId());
        JsonNode fallback = together(null, first.getId());
        assertThat(fallback.get("source").asString()).isEqualTo("POPULAR");
        assertThat(ids(fallback)).doesNotContain(first.getId());

        mvc.perform(get("/api/recommendations/together")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/recommendations/together").param("productId", "0"))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/recommendations/together").param("productId", "999999999"))
            .andExpect(status().isNotFound());
        String[] tooMany = new String[101];
        java.util.Arrays.fill(tooMany, first.getId().toString());
        mvc.perform(get("/api/recommendations/together").param("productId", tooMany))
            .andExpect(status().isBadRequest());
    }

    @Test
    void ignoresUnpaidAndFullyRefundedOrdersAndUsesLatestPayment() throws Exception {
        User buyer = user();
        Category books = category("Books");
        Product source = product("Source", books, 2);
        Product related = product("Related", books, 2);
        order(buyer, OrderStatus.DELIVERED, source, related);
        unpaidOrder(buyer, OrderStatus.CONFIRMED, source, related);
        Order refunded = order(buyer, OrderStatus.CONFIRMED, source, related);
        payment(refunded, PaymentStatus.REFUNDED);

        JsonNode guest = together(null, source.getId());
        assertThat(guest.get("source").asString()).isEqualTo("POPULAR");
        assertThat(ids(guest)).doesNotContain(source.getId());

        User unpaidBuyer = user();
        unpaidOrder(unpaidBuyer, OrderStatus.CONFIRMED, source);
        JsonNode personal = response("/api/recommendations", unpaidBuyer);
        assertThat(personal.get("source").asString()).isEqualTo("POPULAR");
        mvc.perform(post("/api/wishlist/{id}", source.getId()).header("Authorization", bearer(unpaidBuyer)))
            .andExpect(status().isOk());
        personal = response("/api/recommendations", unpaidBuyer);
        assertThat(personal.get("source").asString()).isEqualTo("PERSONALIZED");
        assertThat(ids(personal)).contains(source.getId());
    }

    private JsonNode response(String url, User user) throws Exception {
        var request = get(url);
        if (user != null) request.header("Authorization", bearer(user));
        String body = mvc.perform(request).andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body);
    }

    private JsonNode together(User user, long id) throws Exception {
        var request = get("/api/recommendations/together").param("productId", Long.toString(id));
        if (user != null) request.header("Authorization", bearer(user));
        return mapper.readTree(mvc.perform(request).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString());
    }

    private List<Long> ids(JsonNode response) {
        List<Long> result = new ArrayList<>();
        response.get("products").forEach(product -> result.add(product.get("id").asLong()));
        return result;
    }

    private String bearer(User user) {
        return "Bearer " + jwt.generateToken(user);
    }

    private User user() {
        User user = new User();
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        return users.saveAndFlush(user);
    }

    private Category category(String name) {
        Category category = new Category();
        String uniqueName = name + "-" + UUID.randomUUID();
        category.setName(uniqueName);
        category.setNameKey(uniqueName.toLowerCase());
        return categories.saveAndFlush(category);
    }

    private Product product(String name, Category category, int stock) {
        Product product = new Product();
        product.setName(name);
        product.setSku(UUID.randomUUID().toString());
        product.setPrice(new BigDecimal("10.00"));
        product.setStockQuantity(stock);
        product.setCategory(category);
        return products.saveAndFlush(product);
    }

    private Product variant(Product root, int stock) {
        Product variant = new Product();
        variant.setName(root.getName());
        variant.setSku(UUID.randomUUID().toString());
        variant.setPrice(root.getPrice());
        variant.setStockQuantity(stock);
        variant.setParentProduct(root);
        variant.setVariantSize("M");
        return products.saveAndFlush(variant);
    }

    private Order order(User user, OrderStatus status, Product... products) {
        Order order = unpaidOrder(user, status, products);
        payment(order, PaymentStatus.SUCCEEDED);
        return order;
    }

    private Order unpaidOrder(User user, OrderStatus status, Product... products) {
        Order order = new Order();
        order.setUser(user);
        order.setOrderNumber(UUID.randomUUID().toString());
        order.setIdempotencyKey(UUID.randomUUID().toString());
        order.setStatus(status);
        for (Product product : products) {
            OrderItem item = new OrderItem();
            item.setProduct(product);
            item.setSkuSnapshot(product.getSku());
            item.setProductNameSnapshot(product.getName());
            item.setQuantity(1);
            item.setUnitPriceSnapshot(product.getPrice());
            item.setLineTotal(product.getPrice());
            order.addItem(item);
        }
        return orders.saveAndFlush(order);
    }

    private void payment(Order order, PaymentStatus status) {
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(BigDecimal.TEN);
        payment.setStatus(status);
        payment.setPaymentMethod("MOCK");
        payment.setProviderReference(UUID.randomUUID().toString());
        payment.setIdempotencyKey(UUID.randomUUID().toString());
        payments.saveAndFlush(payment);
    }

    private void review(OrderItem item, ProductReviewStatus status) {
        ProductReview review = new ProductReview();
        review.setProduct(item.getProduct());
        review.setOrderItem(item);
        review.setUser(item.getOrder().getUser());
        review.setRating(5);
        review.setReviewText("Good");
        review.setStatus(status);
        reviews.saveAndFlush(review);
    }
}
