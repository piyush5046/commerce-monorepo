package com.example.commerce.service;

import com.example.commerce.dto.AbandonedCartPreferencesResponseDTO;
import com.example.commerce.entity.CartItem;
import com.example.commerce.entity.User;
import com.example.commerce.repository.CartItemRepository;
import com.example.commerce.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AbandonedCartReminderService {
    private static final int BATCH_SIZE = 50;
    private static final String EVENT_PREFIX = "cart-reminder:";

    private final UserRepository users;
    private final CartItemRepository cartItems;
    private final NotificationOutboxService notifications;
    private final Duration delay;
    private final String frontendBaseUrl;

    public AbandonedCartReminderService(
        UserRepository users,
        CartItemRepository cartItems,
        NotificationOutboxService notifications,
        @Value("${app.cart-reminders.delay:PT24H}") Duration delay,
        @Value("${app.frontend.base-url:http://localhost:4200}") String frontendBaseUrl
    ) {
        if (delay.isNegative() || delay.isZero()) {
            throw new IllegalArgumentException("Abandoned-cart reminder delay must be greater than zero.");
        }
        this.users = users;
        this.cartItems = cartItems;
        this.notifications = notifications;
        this.delay = delay;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    @Transactional(readOnly = true)
    public AbandonedCartPreferencesResponseDTO getPreferences(String email) {
        return new AbandonedCartPreferencesResponseDTO(findUser(email).isAbandonedCartEmailEnabled());
    }

    @Transactional
    public AbandonedCartPreferencesResponseDTO updatePreferences(String email, boolean enabled) {
        User user = findUser(email);
        boolean wasEnabled = user.isAbandonedCartEmailEnabled();
        user.setAbandonedCartEmailEnabled(enabled);
        if (enabled && !wasEnabled && cartItems.existsByUserId(user.getId())) {
            recordCartChange(user);
        } else if (!enabled) {
            notifications.cancelPendingCartReminders(user.getId());
        }
        return new AbandonedCartPreferencesResponseDTO(user.isAbandonedCartEmailEnabled());
    }

    public void recordCartChange(User user) {
        user.setCartUpdatedAt(Instant.now());
        user.incrementCartVersion();
        notifications.cancelPendingCartReminders(user.getId());
    }

    @Transactional
    public int queueDueReminders(Instant now) {
        Instant cutoff = now.minus(delay);
        List<Long> candidateIds = users.findAbandonedCartReminderCandidateIds(cutoff, PageRequest.of(0, BATCH_SIZE));
        int queued = 0;
        for (Long userId : candidateIds) {
            User user = users.findByIdForUpdate(userId).orElse(null);
            if (!isEligible(user, cutoff)) continue;
            List<CartItem> items = cartItems.findAllByUserIdOrderById(userId);
            if (items.isEmpty()) continue;

            long cartVersion = user.getCartVersion();
            notifications.enqueueAccountMessage(
                EVENT_PREFIX + userId + ":" + cartVersion,
                user.getEmail(),
                "Your cart is waiting for you",
                reminderBody(user, items)
            );
            user.setLastCartReminderVersion(cartVersion);
            queued++;
        }
        return queued;
    }

    @Transactional(readOnly = true)
    public boolean isCurrentReminder(String eventKey) {
        Optional<ReminderVersion> reminder = parseReminderVersion(eventKey);
        if (reminder.isEmpty()) return false;
        ReminderVersion version = reminder.get();
        User user = users.findById(version.userId()).orElse(null);
        return user != null
            && user.isAbandonedCartEmailEnabled()
            && user.isEmailVerified()
            && user.getCartVersion() == version.cartVersion()
            && user.getLastCartReminderVersion() == version.cartVersion()
            && cartItems.existsByUserId(user.getId());
    }

    public static boolean isReminderEvent(String eventKey) {
        return eventKey != null && eventKey.startsWith(EVENT_PREFIX);
    }

    private boolean isEligible(User user, Instant cutoff) {
        return user != null
            && user.isAbandonedCartEmailEnabled()
            && user.isEmailVerified()
            && user.getCartUpdatedAt() != null
            && !user.getCartUpdatedAt().isAfter(cutoff)
            && user.getLastCartReminderVersion() < user.getCartVersion();
    }

    private String reminderBody(User user, List<CartItem> items) {
        StringBuilder body = new StringBuilder();
        body.append("Hi");
        if (user.getDisplayName() != null && !user.getDisplayName().isBlank()) {
            body.append(' ').append(user.getDisplayName().trim());
        }
        body.append(",\n\nYour shopping cart is still saved for you.\n");
        long itemCount = 0;
        int displayedLines = Math.min(items.size(), 10);
        for (int index = 0; index < items.size(); index++) {
            CartItem item = items.get(index);
            var product = item.getProduct();
            String name = product.getParentProduct() == null
                ? product.getName()
                : product.getParentProduct().getName();
            itemCount = Math.addExact(itemCount, (long) item.getQuantity());
            if (index < displayedLines) {
                if (name.length() > 120) name = name.substring(0, 120);
                body.append("- ").append(name).append(" (").append(product.getSku()).append(") x ")
                    .append(item.getQuantity()).append('\n');
            }
        }
        if (items.size() > displayedLines) {
            body.append("- And ").append(items.size() - displayedLines).append(" more cart line(s).\n");
        }
        body.append("\n").append(itemCount).append(" item(s) are saved in your cart.\n")
            .append("Prices and availability may change. Return to checkout: ")
            .append(checkoutUrl()).append("\n\n")
            .append("You can turn off abandoned-cart reminders under Account settings.");
        return body.toString();
    }

    private String checkoutUrl() {
        return frontendBaseUrl.replaceAll("/+$", "") + "/checkout";
    }

    private Optional<ReminderVersion> parseReminderVersion(String eventKey) {
        if (!isReminderEvent(eventKey)) return Optional.empty();
        String[] parts = eventKey.split(":", -1);
        if (parts.length != 3) return Optional.empty();
        try {
            return Optional.of(new ReminderVersion(Long.parseLong(parts[1]), Long.parseLong(parts[2])));
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
    }

    private User findUser(String email) {
        return users.findByEmailIgnoreCase(email)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found."));
    }

    private record ReminderVersion(long userId, long cartVersion) {}
}
