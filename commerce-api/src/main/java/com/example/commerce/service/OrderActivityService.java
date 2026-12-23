package com.example.commerce.service;

import com.example.commerce.entity.Order;
import com.example.commerce.entity.OrderActivity;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.OrderActivityRepository;
import com.example.commerce.repository.OrderRepository;
import com.example.commerce.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderActivityService {
    private final OrderActivityRepository activities;
    private final OrderRepository orders;
    private final UserRepository users;

    public OrderActivityService(OrderActivityRepository activities, OrderRepository orders, UserRepository users) {
        this.activities = activities;
        this.orders = orders;
        this.users = users;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Order order, String category, String status, String actor) {
        activities.save(new OrderActivity(order.getId(), category, status, actor));
    }

    @Transactional(readOnly = true)
    public Timeline list(Long orderId, Authentication auth, int page, int size) {
        if (auth == null || auth.getName() == null) throw new AccessDeniedException("Authentication required");
        var user = users.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
        var order = orders.findById(orderId)
            .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (!admin && (order.getUser() == null || !order.getUser().getId().equals(user.getId()))) {
            throw new AccessDeniedException("You do not have access to this order");
        }
        var result = activities.findByOrderIdOrderByIdAsc(orderId, PageRequest.of(page, size));
        return new Timeline(result.getContent().stream()
            .map(event -> new Event(event.getId(), event.getCategory(), event.getStatus(),
                event.getCreatedAt(), admin ? event.getActor() : null)).toList(),
            result.getNumber(), result.hasNext());
    }

    public record Event(Long id, String category, String status, Instant createdAt, String actor) {}
    public record Timeline(List<Event> events, int page, boolean hasNext) {}
}
