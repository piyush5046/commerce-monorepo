package com.example.commerce.service;

import com.example.commerce.dto.ProductResponseDTO;
import com.example.commerce.repository.UserRepository;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class RecommendationService {
    private static final int LIMIT = 4;
    private static final String RATINGS = """
        ratings AS (
            SELECT product_id, AVG(rating) AS average_rating, COUNT(*) AS review_count
            FROM product_reviews WHERE status = 'APPROVED' GROUP BY product_id
        )
        """;
    private static final String AVAILABLE = """
        p.parent_product_id IS NULL
        AND (p.stock_quantity > 0 OR EXISTS (
            SELECT 1 FROM products variant
            WHERE variant.parent_product_id = p.id AND variant.stock_quantity > 0
        ))
        AND NOT EXISTS (
            SELECT 1 FROM order_items bought
            JOIN orders own_order ON own_order.id = bought.order_id
            JOIN products bought_sku ON bought_sku.id = bought.product_id
            WHERE own_order.user_id = :userId
              AND own_order.status IN ('CONFIRMED', 'SHIPPED', 'DELIVERED')
              AND
        """ + paidOrder("own_order") + """
              AND COALESCE(bought_sku.parent_product_id, bought_sku.id) = p.id
        )
        """;
    private static final String PERSONALIZED = """
        WITH interests AS (
            SELECT signals.category_id, SUM(signals.weight) AS score FROM (
                SELECT DISTINCT root.category_id, root.id, 3 AS weight
                FROM order_items item
                JOIN orders customer_order ON customer_order.id = item.order_id
                JOIN products sku ON sku.id = item.product_id
                JOIN products root ON root.id = COALESCE(sku.parent_product_id, sku.id)
                WHERE customer_order.user_id = :userId
                  AND customer_order.status IN ('CONFIRMED', 'SHIPPED', 'DELIVERED')
                  AND
        """ + paidOrder("customer_order") + """
                  AND root.category_id IS NOT NULL
                UNION ALL
                SELECT DISTINCT root.category_id, root.id, 2 AS weight
                FROM wishlist_items item
                JOIN products root ON root.id = item.product_id
                WHERE item.user_id = :userId AND root.category_id IS NOT NULL
            ) signals GROUP BY signals.category_id
        ),
        """ + RATINGS + """
        SELECT p.id, COALESCE(interests.score, 0) AS score
        FROM products p
        LEFT JOIN interests ON interests.category_id = p.category_id
        LEFT JOIN ratings ON ratings.product_id = p.id
        WHERE
        """ + AVAILABLE + """
        ORDER BY score DESC, COALESCE(ratings.average_rating, 0) DESC,
                 COALESCE(ratings.review_count, 0) DESC, p.id ASC
        LIMIT :resultLimit
        """;
    private static final String TOGETHER = """
        WITH pairs AS (
            SELECT COALESCE(sku.parent_product_id, sku.id) AS product_id,
                   COUNT(DISTINCT customer_order.id) AS order_count
            FROM products source_sku
            JOIN order_items source_item ON source_item.product_id = source_sku.id
            JOIN orders customer_order ON customer_order.id = source_item.order_id
            JOIN order_items item ON item.order_id = customer_order.id
            JOIN products sku ON sku.id = item.product_id
            WHERE customer_order.status IN ('CONFIRMED', 'SHIPPED', 'DELIVERED')
              AND
        """ + paidOrder("customer_order") + """
              AND (source_sku.id IN (:sourceIds) OR source_sku.parent_product_id IN (:sourceIds))
            GROUP BY COALESCE(sku.parent_product_id, sku.id)
            HAVING COUNT(DISTINCT customer_order.id) >= 2
        ),
        """ + RATINGS + """
        SELECT p.id, pairs.order_count AS score
        FROM products p
        JOIN pairs ON pairs.product_id = p.id
        LEFT JOIN ratings ON ratings.product_id = p.id
        WHERE p.id NOT IN (:sourceIds) AND
        """ + AVAILABLE + """
        ORDER BY pairs.order_count DESC, COALESCE(ratings.average_rating, 0) DESC,
                 COALESCE(ratings.review_count, 0) DESC, p.id ASC
        LIMIT :resultLimit
        """;
    private static final String POPULAR = """
        WITH
        """ + RATINGS + """
        SELECT p.id, 0 AS score
        FROM products p LEFT JOIN ratings ON ratings.product_id = p.id
        WHERE p.id NOT IN (:sourceIds) AND
        """ + AVAILABLE + """
        ORDER BY COALESCE(ratings.average_rating, 0) DESC,
                 COALESCE(ratings.review_count, 0) DESC, p.id ASC
        LIMIT :resultLimit
        """;

    private final NamedParameterJdbcTemplate jdbc;
    private final ProductService productService;
    private final UserRepository users;

    private static String paidOrder(String orderAlias) {
        return """
            EXISTS (
                SELECT 1 FROM payments payment
                WHERE payment.order_id = %s.id
                  AND payment.status IN ('SUCCEEDED', 'PARTIALLY_REFUNDED', 'REFUND_PENDING', 'REFUND_FAILED')
                  AND NOT EXISTS (
                      SELECT 1 FROM payments newer
                      WHERE newer.order_id = payment.order_id
                        AND (newer.created_at > payment.created_at
                            OR (newer.created_at = payment.created_at AND newer.id > payment.id))
                  )
            )
            """.formatted(orderAlias);
    }

    public RecommendationService(NamedParameterJdbcTemplate jdbc, ProductService productService, UserRepository users) {
        this.jdbc = jdbc;
        this.productService = productService;
        this.users = users;
    }

    public Recommendations personalized(Authentication auth) {
        var params = parameters(auth);
        List<RankedProduct> ranked = query(PERSONALIZED, params);
        String source = !ranked.isEmpty() && ranked.getFirst().score() > 0 ? "PERSONALIZED" : "POPULAR";
        return response(source, ranked);
    }

    public Recommendations together(Authentication auth, List<Long> productIds) {
        if (productIds == null || productIds.isEmpty() || productIds.size() > 100
            || productIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide between 1 and 100 valid product IDs");
        }
        Set<Long> uniqueIds = new LinkedHashSet<>(productIds);
        var matches = jdbc.query(
            "SELECT id, COALESCE(parent_product_id, id) AS root_id FROM products WHERE id IN (:ids)",
            new MapSqlParameterSource("ids", uniqueIds),
            (row, index) -> new RootProduct(row.getLong("id"), row.getLong("root_id"))
        );
        if (matches.size() != uniqueIds.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "One or more products were not found");
        }
        var roots = new LinkedHashSet<>(matches.stream().map(RootProduct::rootId).toList());
        var params = parameters(auth).addValue("sourceIds", new ArrayList<>(roots));
        List<RankedProduct> ranked = query(TOGETHER, params);
        if (!ranked.isEmpty()) return response("TOGETHER", ranked);
        return response("POPULAR", query(POPULAR, params));
    }

    private MapSqlParameterSource parameters(Authentication auth) {
        long userId = auth == null ? -1 : users.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found")).getId();
        return new MapSqlParameterSource().addValue("userId", userId).addValue("resultLimit", LIMIT);
    }

    private List<RankedProduct> query(String sql, MapSqlParameterSource params) {
        return jdbc.query(sql, params, (row, index) -> new RankedProduct(row.getLong("id"), row.getLong("score")));
    }

    private Recommendations response(String source, List<RankedProduct> ranked) {
        return new Recommendations(source, productService.getProductsByIds(ranked.stream().map(RankedProduct::id).toList()));
    }

    private record RankedProduct(long id, long score) {}
    private record RootProduct(long id, long rootId) {}
    public record Recommendations(String source, List<ProductResponseDTO> products) {}
}
