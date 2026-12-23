package com.example.commerce.repository;

import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where upper(user.email) = upper(:email)")
    Optional<User> findByEmailForUpdate(@Param("email") String email);
    boolean existsByEmailIgnoreCase(String email);
    List<User> findAllByRole(Role role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    @Query("""
        select u.id from User u
        where u.abandonedCartEmailEnabled = true
          and u.emailVerified = true
          and u.cartUpdatedAt is not null
          and u.cartUpdatedAt <= :cutoff
          and u.lastCartReminderVersion < u.cartVersion
          and exists (select item.id from CartItem item where item.user.id = u.id)
        order by u.cartUpdatedAt, u.id
        """)
    List<Long> findAbandonedCartReminderCandidateIds(@Param("cutoff") Instant cutoff, Pageable pageable);
}