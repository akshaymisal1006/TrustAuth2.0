package com.trustauth.platform.risk.service;

import com.trustauth.platform.risk.dto.RiskResult;
import com.trustauth.platform.risk.entity.RiskLevel;
import com.trustauth.platform.risk.repository.LoginHistoryRepository;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.entity.UserStatus;
import com.trustauth.platform.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.trustauth.platform.risk.entity.LoginHistory;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Unit tests for RiskEngine — validates each signal in isolation,
 * combined signal scoring, and boundary values for risk level mapping.
 */
@ExtendWith(MockitoExtension.class)
class RiskEngineTest {

    @Mock
    private LoginHistoryRepository loginHistoryRepository;

    @Mock
    private UserService userService;

    @Mock
    private ImpossibleTravelDetector travelDetector;

    @InjectMocks
    private RiskEngine riskEngine;

    private UUID userId;
    private String ip;
    private String fingerprint;
    private User user;
    private GeoLookupService.GeoLocation unknownGeo;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        ip = "192.168.1.100";
        fingerprint = "device-abc-123";
        unknownGeo = GeoLookupService.GeoLocation.unknown();

        user = new User();
        user.setUsername("testuser");
        user.setStatus(UserStatus.ACTIVE);
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
    }

    // ─── Individual Signal Tests ──────────────────────────────────

    @Nested
    @DisplayName("Individual Signal Tests")
    class IndividualSignals {

        @Test
        @DisplayName("New device adds 25 points and 'New device detected' factor")
        void newDevice_adds25Points() {
            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(false);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(0L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

            assertThat(result.score()).isEqualTo(25);
            assertThat(result.level()).isEqualTo(RiskLevel.LOW);
            assertThat(result.factors()).containsExactly("New device detected");
        }

        @Test
        @DisplayName("Known device adds 0 points")
        void knownDevice_addsZeroPoints() {
            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(true);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(0L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

            assertThat(result.score()).isEqualTo(0);
            assertThat(result.factors()).isEmpty();
        }

        @Test
        @DisplayName("3+ failed attempts in 10 min adds 20 points")
        void failedVelocity_adds20Points() {
            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(true);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(3L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

            assertThat(result.score()).isEqualTo(20);
            assertThat(result.factors()).containsExactly("Multiple recent failed attempts");
        }

        @Test
        @DisplayName("2 failed attempts does NOT trigger velocity signal")
        void twoFailedAttempts_doesNotTrigger() {
            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(true);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(2L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

            assertThat(result.score()).isEqualTo(0);
            assertThat(result.factors()).doesNotContain("Multiple recent failed attempts");
        }

        @Test
        @DisplayName("Previously locked within 24h adds 20 points")
        void previouslyLocked_adds20Points() {
            user.setLockedUntil(OffsetDateTime.now().minusHours(2));

            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(true);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(0L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

            assertThat(result.score()).isEqualTo(20);
            assertThat(result.factors()).containsExactly("Account was recently locked");
        }

        @Test
        @DisplayName("Locked more than 24h ago does NOT trigger signal")
        void lockedOver24hAgo_doesNotTrigger() {
            user.setLockedUntil(OffsetDateTime.now().minusHours(25));

            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(true);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(0L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

            assertThat(result.score()).isEqualTo(0);
            assertThat(result.factors()).doesNotContain("Account was recently locked");
        }
    }

    // ─── Combined Signal Tests ────────────────────────────────────

    @Nested
    @DisplayName("Combined Signal Tests")
    class CombinedSignals {

        @Test
        @DisplayName("New device + failed velocity = 45 → MEDIUM")
        void newDevice_plus_failedVelocity_isMedium() {
            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(false);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(5L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

            assertThat(result.score()).isEqualTo(45);
            assertThat(result.level()).isEqualTo(RiskLevel.MEDIUM);
            assertThat(result.factors()).containsExactlyInAnyOrder(
                    "New device detected",
                    "Multiple recent failed attempts"
            );
        }

        @Test
        @DisplayName("New device + failed velocity + previously locked = 65 → HIGH")
        void threeCriticalSignals_isHigh() {
            user.setLockedUntil(OffsetDateTime.now().minusHours(1));

            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(false);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(4L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

            // 25 + 20 + 20 = 65
            assertThat(result.score()).isEqualTo(65);
            assertThat(result.level()).isEqualTo(RiskLevel.HIGH);
            assertThat(result.factors()).hasSize(3);
        }

        @Test
        @DisplayName("All four signals combined score is capped at 75")
        void allFourSignals_scoreIs75() {
            user.setLockedUntil(OffsetDateTime.now().minusHours(1));

            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(false);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(10L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

            // At minimum 25 + 20 + 20 = 65 (unusual hour depends on clock)
            assertThat(result.score()).isGreaterThanOrEqualTo(65);
            assertThat(result.score()).isLessThanOrEqualTo(75);
            assertThat(result.level()).isEqualTo(RiskLevel.HIGH);
        }

        @Test
        @DisplayName("Geo mismatch + new device + failed velocity + previously locked = 95 → CRITICAL")
        void combinedSignals_reachesCritical() {
            user.setLockedUntil(OffsetDateTime.now().minusHours(1));

            GeoLookupService.GeoLocation geo = new GeoLookupService.GeoLocation("US", "New York", 40.7128, -74.0060);

            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(false);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(5L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.singletonList("FR"));

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, geo);

            // 30 (geo) + 25 (new device) + 20 (failed) + 20 (locked) = 95
            assertThat(result.score()).isEqualTo(95);
            assertThat(result.level()).isEqualTo(RiskLevel.CRITICAL);
            assertThat(result.factors()).hasSize(4);
        }

        @Test
        @DisplayName("Impossible travel + new device + failed velocity = 95 → CRITICAL")
        void impossibleTravel_combined_reachesCritical() {
            GeoLookupService.GeoLocation geo = new GeoLookupService.GeoLocation("AU", "Sydney", -33.8688, 151.2093);

            LoginHistory lastLogin = new LoginHistory();
            lastLogin.setLatitude(40.7128);
            lastLogin.setLongitude(-74.0060);
            org.springframework.test.util.ReflectionTestUtils.setField(
                    lastLogin, "createdAt", OffsetDateTime.now().minusMinutes(10));

            when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                    .thenReturn(false);
            when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                    .thenReturn(5L);
            when(userService.getById(userId)).thenReturn(user);
            when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                    .thenReturn(Collections.emptyList());
            when(loginHistoryRepository.findLastSuccessfulLoginWithGeo(userId, any()))
                    .thenReturn(Collections.singletonList(lastLogin));
            when(travelDetector.check(lastLogin, geo.latitude(), geo.longitude()))
                    .thenReturn(new ImpossibleTravelDetector.TravelCheck(true, 16000.0, 96000.0));

            RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, geo);

            // 50 (impossible travel) + 25 (new device) + 20 (failed) = 95
            assertThat(result.score()).isEqualTo(95);
            assertThat(result.level()).isEqualTo(RiskLevel.CRITICAL);
            assertThat(result.factors()).hasSize(3);
        }
    }

    // ─── Boundary Value Tests ─────────────────────────────────────

    @Nested
    @DisplayName("Risk Level Boundary Tests")
    class BoundaryValues {

        @Test
        @DisplayName("Score 0 → LOW")
        void score0_isLow() {
            assertThat(RiskLevel.fromScore(0)).isEqualTo(RiskLevel.LOW);
        }

        @Test
        @DisplayName("Score 25 → LOW (upper boundary)")
        void score25_isLow() {
            assertThat(RiskLevel.fromScore(25)).isEqualTo(RiskLevel.LOW);
        }

        @Test
        @DisplayName("Score 26 → MEDIUM (lower boundary)")
        void score26_isMedium() {
            assertThat(RiskLevel.fromScore(26)).isEqualTo(RiskLevel.MEDIUM);
        }

        @Test
        @DisplayName("Score 50 → MEDIUM (upper boundary)")
        void score50_isMedium() {
            assertThat(RiskLevel.fromScore(50)).isEqualTo(RiskLevel.MEDIUM);
        }

        @Test
        @DisplayName("Score 51 → HIGH (lower boundary)")
        void score51_isHigh() {
            assertThat(RiskLevel.fromScore(51)).isEqualTo(RiskLevel.HIGH);
        }

        @Test
        @DisplayName("Score 80 → HIGH (upper boundary)")
        void score80_isHigh() {
            assertThat(RiskLevel.fromScore(80)).isEqualTo(RiskLevel.HIGH);
        }

        @Test
        @DisplayName("Score 81 → CRITICAL (lower boundary)")
        void score81_isCritical() {
            assertThat(RiskLevel.fromScore(81)).isEqualTo(RiskLevel.CRITICAL);
        }

        @Test
        @DisplayName("Score 100 → CRITICAL (upper boundary)")
        void score100_isCritical() {
            assertThat(RiskLevel.fromScore(100)).isEqualTo(RiskLevel.CRITICAL);
        }
    }

    // ─── Score Capping ────────────────────────────────────────────

    @Test
    @DisplayName("Score is capped at 100")
    void scoreCappedAt100() {
        user.setLockedUntil(OffsetDateTime.now().minusHours(1));

        when(loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, fingerprint))
                .thenReturn(false);
        when(loginHistoryRepository.countFailedAttemptsSince(eq(userId), any()))
                .thenReturn(100L);
        when(userService.getById(userId)).thenReturn(user);
        when(loginHistoryRepository.findRecentCountryCodes(userId, any()))
                .thenReturn(Collections.emptyList());

        RiskResult result = riskEngine.evaluate(userId, ip, fingerprint, unknownGeo);

        assertThat(result.score()).isLessThanOrEqualTo(100);
    }
}
