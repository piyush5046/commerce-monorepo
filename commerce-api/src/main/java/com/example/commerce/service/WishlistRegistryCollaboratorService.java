package com.example.commerce.service;

import com.example.commerce.dto.WishlistRegistryCollaboratorDTO;
import com.example.commerce.dto.WishlistRegistryDTO;
import com.example.commerce.dto.WishlistRegistryInvitationDTO;
import com.example.commerce.dto.WishlistRegistryInviteRequestDTO;
import com.example.commerce.entity.User;
import com.example.commerce.entity.WishlistRegistryCollaborator;
import com.example.commerce.entity.WishlistRegistryCollaboratorStatus;
import com.example.commerce.entity.WishlistShareLink;
import com.example.commerce.exception.ResourceNotFoundException;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.repository.WishlistRegistryCollaboratorRepository;
import com.example.commerce.repository.WishlistShareLinkRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class WishlistRegistryCollaboratorService {

    private final WishlistRegistryCollaboratorRepository collaborators;
    private final WishlistShareLinkRepository shareLinks;
    private final UserRepository users;
    private final WishlistRegistryAccessService registryAccess;
    private final NotificationOutboxService notifications;
    private final String frontendBaseUrl;

    public WishlistRegistryCollaboratorService(
        WishlistRegistryCollaboratorRepository collaborators,
        WishlistShareLinkRepository shareLinks,
        UserRepository users,
        WishlistRegistryAccessService registryAccess,
        NotificationOutboxService notifications,
        @Value("${app.frontend.base-url:http://localhost:4200}") String frontendBaseUrl
    ) {
        this.collaborators = collaborators;
        this.shareLinks = shareLinks;
        this.users = users;
        this.registryAccess = registryAccess;
        this.notifications = notifications;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    @Transactional
    public WishlistRegistryCollaboratorDTO invite(
        Authentication auth,
        Long registryId,
        WishlistRegistryInviteRequestDTO request
    ) {
        User owner = resolveUserForUpdate(auth);
        WishlistShareLink registry = registryAccess.requireOwnedRegistryForUpdate(owner.getId(), registryId);
        String email = request.email().strip();
        User invitee = users.findByEmailIgnoreCase(email)
            .orElseThrow(() -> new ResourceNotFoundException("No account was found for that email."));
        if (invitee.getId().equals(owner.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot invite yourself.");
        }
        if (collaborators.findByRegistryIdAndUserId(registryId, invitee.getId()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That person already has an invitation.");
        }

        WishlistRegistryCollaborator invitation = new WishlistRegistryCollaborator();
        invitation.setRegistry(registry);
        invitation.setUser(invitee);
        invitation = collaborators.saveAndFlush(invitation);
        String displayName = owner.getDisplayName() == null || owner.getDisplayName().isBlank()
            ? "A registry owner"
            : owner.getDisplayName().strip();
        String registryUrl = frontendBaseUrl.replaceAll("/+$", "") + "/wishlist";
        notifications.enqueueAccountMessage(
            "wishlist-registry-invitation:" + invitation.getId(),
            invitee.getEmail(),
            "Gift registry co-manager invitation",
            displayName + " invited you to help manage the \"" + registry.getRegistryName()
                + "\" gift registry.\nSign in to review and accept or decline the invitation: " + registryUrl
        );
        return toCollaboratorDTO(invitation);
    }

    public List<WishlistRegistryInvitationDTO> getPendingInvitations(Authentication auth) {
        User user = resolveUser(auth);
        return collaborators.findAllByUserIdAndStatusOrderByInvitedAtAsc(
            user.getId(),
            WishlistRegistryCollaboratorStatus.PENDING
        ).stream().map(this::toInvitationDTO).toList();
    }

    @Transactional
    public WishlistRegistryDTO acceptInvitation(Authentication auth, Long invitationId) {
        User user = resolveUserForUpdate(auth);
        WishlistRegistryCollaborator invitation = collaborators
            .findByIdAndUserIdAndStatusForUpdate(
                invitationId,
                user.getId(),
                WishlistRegistryCollaboratorStatus.PENDING
            )
            .orElseThrow(() -> new ResourceNotFoundException("Registry invitation not found."));
        invitation.accept(Instant.now());
        collaborators.save(invitation);
        return registryAccess.toDTO(invitation.getRegistry(), false);
    }

    @Transactional
    public void declineInvitation(Authentication auth, Long invitationId) {
        User user = resolveUserForUpdate(auth);
        WishlistRegistryCollaborator invitation = collaborators
            .findByIdAndUserIdAndStatusForUpdate(
                invitationId,
                user.getId(),
                WishlistRegistryCollaboratorStatus.PENDING
            )
            .orElseThrow(() -> new ResourceNotFoundException("Registry invitation not found."));
        collaborators.delete(invitation);
    }

    public List<WishlistRegistryCollaboratorDTO> getCollaborators(Authentication auth, Long registryId) {
        User owner = resolveUser(auth);
        requireOwnedRegistry(owner.getId(), registryId);
        return collaborators.findAllByRegistryIdOrderByInvitedAtAsc(registryId).stream()
            .map(this::toCollaboratorDTO)
            .toList();
    }

    @Transactional
    public void revoke(Authentication auth, Long registryId, Long userId) {
        User owner = resolveUserForUpdate(auth);
        registryAccess.requireOwnedRegistryForUpdate(owner.getId(), registryId);
        WishlistRegistryCollaborator membership = collaborators
            .findByRegistryIdAndUserIdForUpdate(registryId, userId)
            .orElseThrow(() -> new ResourceNotFoundException("Registry collaborator not found."));
        collaborators.delete(membership);
    }

    private WishlistRegistryCollaboratorDTO toCollaboratorDTO(WishlistRegistryCollaborator collaborator) {
        User user = collaborator.getUser();
        return new WishlistRegistryCollaboratorDTO(
            user.getId(),
            user.getEmail(),
            user.getDisplayName(),
            collaborator.getStatus().name(),
            collaborator.getInvitedAt(),
            collaborator.getAcceptedAt()
        );
    }

    private WishlistRegistryInvitationDTO toInvitationDTO(WishlistRegistryCollaborator invitation) {
        User owner = invitation.getRegistry().getUser();
        String ownerName = owner.getDisplayName() == null || owner.getDisplayName().isBlank()
            ? "Registry owner"
            : owner.getDisplayName().strip();
        return new WishlistRegistryInvitationDTO(
            invitation.getId(),
            invitation.getRegistry().getId(),
            invitation.getRegistry().getRegistryName(),
            ownerName,
            invitation.getInvitedAt()
        );
    }

    private void requireOwnedRegistry(Long userId, Long registryId) {
        if (shareLinks.findByIdAndUserId(registryId, userId).isEmpty()) {
            throw new ResourceNotFoundException("Gift registry not found.");
        }
    }

    private User resolveUser(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return users.findByEmailIgnoreCase(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }

    private User resolveUserForUpdate(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return users.findByEmailForUpdate(auth.getName())
            .orElseThrow(() -> new AccessDeniedException("Authenticated user not found"));
    }
}
