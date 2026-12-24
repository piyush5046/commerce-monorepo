package com.example.commerce.service;

import com.example.commerce.entity.User;
import com.example.commerce.entity.WishlistShareLink;
import com.example.commerce.repository.WishlistGiftReservationRepository;
import com.example.commerce.repository.WishlistItemRepository;
import com.example.commerce.repository.WishlistShareLinkRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GiftRegistryEventReminderService {

    private final WishlistShareLinkRepository shareLinks;
    private final WishlistItemRepository wishlistItems;
    private final WishlistGiftReservationRepository giftReservations;
    private final NotificationOutboxService notifications;
    private final String frontendBaseUrl;

    public GiftRegistryEventReminderService(
        WishlistShareLinkRepository shareLinks,
        WishlistItemRepository wishlistItems,
        WishlistGiftReservationRepository giftReservations,
        NotificationOutboxService notifications,
        @Value("${app.frontend.base-url:http://localhost:4200}") String frontendBaseUrl
    ) {
        this.shareLinks = shareLinks;
        this.wishlistItems = wishlistItems;
        this.giftReservations = giftReservations;
        this.notifications = notifications;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    @Transactional
    public int queueDueReminders(LocalDate today, Instant now) {
        List<WishlistShareLink> dueLinks = shareLinks.findDueEventRemindersForUpdate(
            today,
            today.plusDays(7)
        );
        int queued = 0;
        for (WishlistShareLink link : dueLinks) {
            User owner = link.getUser();
            if (!owner.isEmailVerified()) continue;

            long desiredQuantity = wishlistItems.sumDesiredGiftQuantityByUserId(owner.getId());
            long purchasedQuantity = giftReservations.sumPurchasedQuantityByUserId(owner.getId());
            long unpurchasedQuantity = Math.max(0, desiredQuantity - purchasedQuantity);
            long daysUntilEvent = ChronoUnit.DAYS.between(today, link.getEventDate());
            String eventKey = "gift-registry-event-reminder:" + link.getId() + ":" + link.getEventDate();

            notifications.enqueueAccountMessage(
                eventKey,
                owner.getEmail(),
                subject(link),
                reminderBody(owner, link, unpurchasedQuantity, daysUntilEvent)
            );
            link.setEventReminderQueuedAt(now);
            shareLinks.save(link);
            queued++;
        }
        return queued;
    }

    private String subject(WishlistShareLink link) {
        String eventName = link.getEventName();
        return eventName == null
            ? "Gift registry event reminder"
            : "Gift registry reminder: " + eventName;
    }

    private String reminderBody(
        User owner,
        WishlistShareLink link,
        long unpurchasedQuantity,
        long daysUntilEvent
    ) {
        String displayName = owner.getDisplayName();
        String greeting = displayName == null || displayName.isBlank()
            ? "Hello,"
            : "Hello " + displayName.trim() + ",";
        String eventName = link.getEventName() == null ? "" : " for " + link.getEventName();
        String dayLabel = daysUntilEvent == 1 ? "day" : "days";
        String outstandingGifts = unpurchasedQuantity == 0
            ? "All requested gifts have been purchased."
            : unpurchasedQuantity + " requested gift(s) remain unpurchased. Reserved gifts are not counted as purchased.";
        String registryUrl = frontendBaseUrl.replaceAll("/+$", "") + "/wishlist";
        return greeting + "\n\nYour gift registry event" + eventName + " is in "
            + daysUntilEvent + " " + dayLabel + " (" + link.getEventDate() + ").\n"
            + outstandingGifts + "\n\nReview your registry: " + registryUrl;
    }
}
