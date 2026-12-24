package com.example.commerce.service;

import com.example.commerce.dto.WishlistRegistryDTO;
import com.example.commerce.entity.WishlistRegistryCollaboratorStatus;
import com.example.commerce.entity.WishlistShareLink;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.WishlistRegistryCollaboratorRepository;
import com.example.commerce.repository.WishlistShareLinkRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class WishlistRegistryAccessService {

    private final WishlistShareLinkRepository shareLinks;
    private final WishlistRegistryCollaboratorRepository collaborators;

    public WishlistRegistryAccessService(
        WishlistShareLinkRepository shareLinks,
        WishlistRegistryCollaboratorRepository collaborators
    ) {
        this.shareLinks = shareLinks;
        this.collaborators = collaborators;
    }

    public List<WishlistShareLink> visibleRegistries(Long userId) {
        List<WishlistShareLink> registries = new ArrayList<>(
            shareLinks.findAllByUserIdOrderByCreatedAtAsc(userId)
        );
        collaborators.findAllByUserIdAndStatusOrderByInvitedAtAsc(
            userId,
            WishlistRegistryCollaboratorStatus.ACCEPTED
        ).stream()
            .map(collaborator -> collaborator.getRegistry())
            .forEach(registries::add);
        return registries.stream()
            .distinct()
            .sorted(Comparator.comparing(WishlistShareLink::getCreatedAt)
                .thenComparing(WishlistShareLink::getId))
            .toList();
    }

    public List<WishlistRegistryDTO> visibleRegistryDTOs(Long userId) {
        return visibleRegistries(userId).stream()
            .map(registry -> toDTO(registry, isOwner(registry, userId)))
            .toList();
    }

    public java.util.Optional<WishlistShareLink> findVisibleRegistry(Long userId, Long registryId) {
        return shareLinks.findByIdAndUserId(registryId, userId)
            .or(() -> collaborators.findByRegistryIdAndUserIdAndStatus(
                registryId,
                userId,
                WishlistRegistryCollaboratorStatus.ACCEPTED
            ).map(collaborator -> collaborator.getRegistry()));
    }

    @Transactional
    public WishlistShareLink requireVisibleRegistryForUpdate(Long userId, Long registryId) {
        var owned = shareLinks.findByIdAndUserIdForUpdate(registryId, userId);
        if (owned.isPresent()) return owned.get();

        var membership = collaborators.findByRegistryIdAndUserIdAndStatusForUpdate(
            registryId,
            userId,
            WishlistRegistryCollaboratorStatus.ACCEPTED
        ).orElseThrow(() -> new ResourceNotFoundException("Gift registry not found."));
        return shareLinks.findByIdForUpdate(membership.getRegistry().getId())
            .orElseThrow(() -> new ResourceNotFoundException("Gift registry not found."));
    }

    @Transactional
    public WishlistShareLink requireOwnedRegistryForUpdate(Long userId, Long registryId) {
        return shareLinks.findByIdAndUserIdForUpdate(registryId, userId)
            .orElseThrow(() -> new ResourceNotFoundException("Gift registry not found."));
    }

    public boolean isOwner(WishlistShareLink registry, Long userId) {
        return registry.getUser().getId().equals(userId);
    }

    public WishlistRegistryDTO toDTO(WishlistShareLink registry, boolean owner) {
        return new WishlistRegistryDTO(
            registry.getId(),
            registry.getRegistryName(),
            registry.isDefaultRegistry(),
            owner,
            registry.isActive(),
            registry.isClosed(),
            registry.getEventName(),
            registry.getEventDate(),
            registry.getEventNote(),
            registry.isEventReminderEnabled(),
            registry.getEventReminderDaysBefore()
        );
    }
}
