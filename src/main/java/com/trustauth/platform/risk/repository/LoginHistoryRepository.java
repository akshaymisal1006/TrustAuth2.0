package com.trustauth.platform.risk.repository;

import com.trustauth.platform.risk.entity.LoginHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// TrustAuth | Module: risk | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_25 + TECH_SPEC_26
@Repository
public interface LoginHistoryRepository extends JpaRepository<LoginHistory, UUID> {

    @Query("SELECT COUNT(l) FROM LoginHistory l WHERE l.userId = :userId AND l.success = false AND l.createdAt >= :since")
    long countFailedAttemptsSince(@Param("userId") UUID userId,
                                  @Param("since") OffsetDateTime since);

    boolean existsByUserIdAndDeviceFingerprint(UUID userId, String deviceFingerprint);

    Optional<LoginHistory> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    // SPEC_25 — Geo mismatch: last 5 distinct countries for a user
    @Query("SELECT DISTINCT l.countryCode FROM LoginHistory l " +
           "WHERE l.userId = :userId AND l.countryCode IS NOT NULL " +
           "ORDER BY l.createdAt DESC")
    List<String> findRecentCountryCodes(@Param("userId") UUID userId, Pageable pageable);

    // SPEC_26 — Impossible travel: last successful login with valid geo data
    @Query("SELECT l FROM LoginHistory l " +
           "WHERE l.userId = :userId " +
           "AND l.success = true " +
           "AND l.latitude IS NOT NULL " +
           "AND l.latitude <> 0 " +
           "ORDER BY l.createdAt DESC")
    List<LoginHistory> findLastSuccessfulLoginWithGeo(
            @Param("userId") UUID userId, Pageable pageable);
}
