package com.example.commerce.service;

import com.example.commerce.dto.WishlistRegistryActivityDTO;
import com.example.commerce.entity.User;
import com.example.commerce.entity.WishlistRegistryActivity;
import com.example.commerce.entity.WishlistShareLink;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.repository.WishlistRegistryActivityRepository;
import java.util.List;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class WishlistRegistryActivityService {

    private final WishlistRegistryActivityRepository activities;
    private final WishlistRegistryAccessService registryAccess;
    private final UserRepository users;

    public WishlistRegistryActivityService(
        WishlistRegistryActivityRepository activities,
        WishlistRegistryAccessService registryAccess,
        UserRepository users
    ) {
        this.activities = activities;
        this.registryAccess = registryAccess;
        this.users = users;
    }

    @Transactional
    public void record(WishlistShareLink registry, User actor, String action, String summary) {
        String actorName = actor.getDisplayName() == null || actor.getDisplayName().isBlank()
            ? actor.getEmail()
            : actor.getDisplayName().strip();
        WishlistRegistryActivity activity = new WishlistRegistryActivity();
        activity.setRegistry(registry);
        activity.setActorName(actorName);
        activity.setAction(action);
        activity.setSummary(summary);
        activities.save(activity);
    }

    public List<WishlistRegistryActivityDTO> getActivity(Authentication auth, Long registryId) {
        User user = resolveUser(auth);
        registryAccess.findVisibleRegistry(user.getId(), registryId)
            .orElseThrow(() -> new ResourceNotFoundException("Gift registry not found."));
        return activities.findTop50ByRegistryIdOrderByOccurredAtDescIdDesc(registryId).stream()
            .map(activity -> new WishlistRegistryActivityDTO(
                activity.getId(),
                activity.getActorName(),
                activity.getAction(),
                activity.getSummary(),
                activity.getOccurredAt()
            ))
            .toList();
    }

    private User resolveUser(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return users.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }
}
