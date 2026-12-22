package com.example.commerce.repository;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderStatus;
import com.example.commerce.entity.Payment;
import com.example.commerce.entity.PaymentStatus;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class OrderSearchSpecification {
    private OrderSearchSpecification() {}

    public static Specification<Order> matching(Long userId, String query, OrderStatus status,
        PaymentStatus paymentStatus, boolean noPayment, Instant from, Instant before) {
        return (order, criteria, cb) -> {
            var conditions = new ArrayList<Predicate>();
            if (userId != null) conditions.add(cb.equal(order.get("user").get("id"), userId));
            if (!query.isBlank()) {
                String pattern = "%" + query.toLowerCase(Locale.ROOT)
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
                conditions.add(cb.like(cb.lower(order.get("orderNumber")), pattern, '!'));
            }
            if (status != null) conditions.add(cb.equal(order.get("status"), status));
            if (from != null) conditions.add(cb.greaterThanOrEqualTo(order.get("createdAt"), from));
            if (before != null) conditions.add(cb.lessThan(order.get("createdAt"), before));
            if (noPayment || paymentStatus != null) {
                var matchingPayment = criteria.subquery(Integer.class);
                var payment = matchingPayment.from(Payment.class);
                var paymentConditions = new ArrayList<Predicate>();
                paymentConditions.add(cb.equal(payment.get("order"), order));
                if (!noPayment) {
                    paymentConditions.add(cb.equal(payment.get("status"), paymentStatus));
                    var newerPayment = matchingPayment.subquery(Integer.class);
                    var newer = newerPayment.from(Payment.class);
                    newerPayment.select(cb.literal(1)).where(
                        cb.equal(newer.get("order"), order),
                        cb.or(
                            cb.greaterThan(newer.<Instant>get("createdAt"), payment.get("createdAt")),
                            cb.and(cb.equal(newer.get("createdAt"), payment.get("createdAt")),
                                cb.greaterThan(newer.<Long>get("id"), payment.get("id")))
                        )
                    );
                    paymentConditions.add(cb.not(cb.exists(newerPayment)));
                }
                matchingPayment.select(cb.literal(1)).where(paymentConditions.toArray(Predicate[]::new));
                conditions.add(noPayment ? cb.not(cb.exists(matchingPayment)) : cb.exists(matchingPayment));
            }
            return cb.and(conditions.toArray(Predicate[]::new));
        };
    }
}
