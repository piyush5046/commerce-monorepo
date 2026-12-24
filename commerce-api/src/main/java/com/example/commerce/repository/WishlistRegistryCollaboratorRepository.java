package com.example.commerce.repository;

import com.example.commerce.entity.WishlistRegistryCollaborator;
import com.example.commerce.entity.WishlistRegistryCollaboratorStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistRegistryCollaboratorRepository
    extends JpaRepository<WishlistRegistryCollaborator, Long> {

    List<WishlistRegistryCollaborator> findAllByRegistryIdOrderByInvitedAtAsc(Long registryId);

    List<WishlistRegistryCollaborator> findAllByUserIdAndStatusOrderByInvitedAtAsc(
        Long userId,
        WishlistRegistryCollaboratorStatus status
    );

    Optional<WishlistRegistryCollaborator> findByRegistryIdAndUserId(Long registryId, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select collaborator from WishlistRegistryCollaborator collaborator
        where collaborator.registry.id = :registryId
          and collaborator.user.id = :userId
        """)
    Optional<WishlistRegistryCollaborator> findByRegistryIdAndUserIdForUpdate(
        @Param("registryId") Long registryId,
        @Param("userId") Long userId
    );

    Optional<WishlistRegistryCollaborator> findByRegistryIdAndUserIdAndStatus(
        Long registryId,
        Long userId,
        WishlistRegistryCollaboratorStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select collaborator from WishlistRegistryCollaborator collaborator
        where collaborator.registry.id = :registryId
          and collaborator.user.id = :userId
          and collaborator.status = :status
        """)
    Optional<WishlistRegistryCollaborator> findByRegistryIdAndUserIdAndStatusForUpdate(
        @Param("registryId") Long registryId,
        @Param("userId") Long userId,
        @Param("status") WishlistRegistryCollaboratorStatus status
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select collaborator from WishlistRegistryCollaborator collaborator
        where collaborator.id = :id
          and collaborator.user.id = :userId
          and collaborator.status = :status
        """)
    Optional<WishlistRegistryCollaborator> findByIdAndUserIdAndStatusForUpdate(
        @Param("id") Long id,
        @Param("userId") Long userId,
        @Param("status") WishlistRegistryCollaboratorStatus status
    );

    void deleteByRegistryIdAndUserId(Long registryId, Long userId);

    void deleteByIdAndUserIdAndStatus(
        Long id,
        Long userId,
        WishlistRegistryCollaboratorStatus status
    );
}
