package com.trustauth.platform.user.repository;

import com.trustauth.platform.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

// TrustAuth | Module: user | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_02_USER.md
@Repository
public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE User u SET u.failedAttempts = u.failedAttempts + 1 WHERE u.id = :userId")
    void incrementFailedAttempts(@Param("userId") UUID userId);

    @Modifying
    @Query("UPDATE User u SET u.failedAttempts = 0, u.lockedUntil = null, u.status = 'ACTIVE' WHERE u.id = :userId")
    void resetLockState(@Param("userId") UUID userId);

    @Modifying
    @Query("UPDATE User u SET u.status = 'LOCKED', u.lockedUntil = :lockedUntil, u.failedAttempts = 0 WHERE u.id = :userId")
    void lockUser(@Param("userId") UUID userId, @Param("lockedUntil") OffsetDateTime lockedUntil);
}
