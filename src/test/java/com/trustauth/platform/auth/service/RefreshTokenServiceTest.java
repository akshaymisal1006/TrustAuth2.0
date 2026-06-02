package com.trustauth.platform.auth.service;

import com.trustauth.platform.auth.entity.RefreshToken;
import com.trustauth.platform.auth.exception.RefreshTokenNotFoundException;
import com.trustauth.platform.auth.repository.RefreshTokenRepository;
import com.trustauth.platform.auth.service.RefreshTokenService.RotateResult;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for RefreshTokenService — covers issuance, rotation with
 * grace period handling, revocation, and expired/reused token rejection.
 */
@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private RefreshTokenService refreshTokenService;

    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        // Set a tenant context for TenantKeyPrefix.key() calls
        TenantContextHolder.setTenantId("test-tenant");
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    // ─── Token Issuance ───────────────────────────────────────────

    @Nested
    @DisplayName("Token Issuance")
    class TokenIssuance {

        @Test
        @DisplayName("issue() returns a raw UUID token")
        void issue_returnsRawToken() {
            when(refreshTokenRepository.save(any(RefreshToken.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            String rawToken = refreshTokenService.issue(userId);

            assertThat(rawToken).isNotNull();
            // Valid UUID format
            assertThat(UUID.fromString(rawToken)).isNotNull();
        }

        @Test
        @DisplayName("issue() persists hashed token, not raw token")
        void issue_persistsHashedToken() {
            ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
            when(refreshTokenRepository.save(captor.capture()))
                    .thenAnswer(inv -> inv.getArgument(0));

            String rawToken = refreshTokenService.issue(userId);

            RefreshToken saved = captor.getValue();
            // The hash in DB must NOT equal the raw token
            assertThat(saved.getTokenHash()).isNotEqualTo(rawToken);
            // SHA-256 hex is always 64 characters
            assertThat(saved.getTokenHash()).hasSize(64);
            assertThat(saved.getUserId()).isEqualTo(userId);
            assertThat(saved.isRevoked()).isFalse();
        }

        @Test
        @DisplayName("issue() sets 7-day expiry")
        void issue_sets7DayExpiry() {
            ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
            when(refreshTokenRepository.save(captor.capture()))
                    .thenAnswer(inv -> inv.getArgument(0));

            refreshTokenService.issue(userId);

            RefreshToken saved = captor.getValue();
            assertThat(saved.getExpiresAt()).isBetween(
                    OffsetDateTime.now().plusDays(6).plusHours(23),
                    OffsetDateTime.now().plusDays(7).plusMinutes(1)
            );
        }
    }

    // ─── Token Rotation ───────────────────────────────────────────

    @Nested
    @DisplayName("Token Rotation")
    class TokenRotation {

        @Test
        @DisplayName("rotate() with valid un-revoked token returns new token")
        void rotate_validToken_returnsNewToken() {
            String rawToken = "some-raw-token-uuid";
            RefreshToken existingToken = new RefreshToken();
            existingToken.setUserId(userId);
            existingToken.setRevoked(false);
            existingToken.setExpiresAt(OffsetDateTime.now().plusDays(5));

            when(refreshTokenRepository.findByTokenHash(anyString()))
                    .thenReturn(Optional.of(existingToken));
            when(refreshTokenRepository.save(any(RefreshToken.class)))
                    .thenAnswer(inv -> inv.getArgument(0));
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);

            RotateResult result = refreshTokenService.rotate(rawToken);

            assertThat(result.rawToken()).isNotNull();
            assertThat(result.rawToken()).isNotEqualTo(rawToken);
            assertThat(result.userId()).isEqualTo(userId);

            // Old token should now be revoked
            assertThat(existingToken.isRevoked()).isTrue();
            assertThat(existingToken.getRotatedAt()).isNotNull();
        }

        @Test
        @DisplayName("rotate() with expired token throws exception")
        void rotate_expiredToken_throws() {
            RefreshToken expiredToken = new RefreshToken();
            expiredToken.setUserId(userId);
            expiredToken.setRevoked(false);
            expiredToken.setExpiresAt(OffsetDateTime.now().minusDays(1));

            when(refreshTokenRepository.findByTokenHash(anyString()))
                    .thenReturn(Optional.of(expiredToken));

            assertThatThrownBy(() -> refreshTokenService.rotate("expired-token"))
                    .isInstanceOf(RefreshTokenNotFoundException.class)
                    .hasMessageContaining("expired");
        }

        @Test
        @DisplayName("rotate() with unknown token throws exception")
        void rotate_unknownToken_throws() {
            when(refreshTokenRepository.findByTokenHash(anyString()))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> refreshTokenService.rotate("unknown-token"))
                    .isInstanceOf(RefreshTokenNotFoundException.class);
        }
    }

    // ─── Grace Period ─────────────────────────────────────────────

    @Nested
    @DisplayName("Grace Period (30 seconds)")
    class GracePeriod {

        @Test
        @DisplayName("Revoked token within 30s grace with cached replacement returns same replacement")
        void revokedWithinGrace_returnsCachedReplacement() {
            RefreshToken revokedToken = new RefreshToken();
            revokedToken.setUserId(userId);
            revokedToken.setRevoked(true);
            revokedToken.setExpiresAt(OffsetDateTime.now().plusDays(5));
            revokedToken.setRotatedAt(OffsetDateTime.now().minusSeconds(10)); // 10 seconds ago

            when(refreshTokenRepository.findByTokenHash(anyString()))
                    .thenReturn(Optional.of(revokedToken));
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(anyString())).thenReturn("cached-replacement-token");

            RotateResult result = refreshTokenService.rotate("old-token");

            assertThat(result.rawToken()).isEqualTo("cached-replacement-token");
            assertThat(result.userId()).isEqualTo(userId);
        }

        @Test
        @DisplayName("Revoked token outside grace window throws exception")
        void revokedOutsideGrace_throws() {
            RefreshToken revokedToken = new RefreshToken();
            revokedToken.setUserId(userId);
            revokedToken.setRevoked(true);
            revokedToken.setExpiresAt(OffsetDateTime.now().plusDays(5));
            revokedToken.setRotatedAt(OffsetDateTime.now().minusSeconds(60)); // 60 seconds ago

            when(refreshTokenRepository.findByTokenHash(anyString()))
                    .thenReturn(Optional.of(revokedToken));

            assertThatThrownBy(() -> refreshTokenService.rotate("old-token"))
                    .isInstanceOf(RefreshTokenNotFoundException.class)
                    .hasMessageContaining("revoked");
        }

        @Test
        @DisplayName("Revoked token within grace but no cached replacement throws exception")
        void revokedWithinGrace_noCachedReplacement_throws() {
            RefreshToken revokedToken = new RefreshToken();
            revokedToken.setUserId(userId);
            revokedToken.setRevoked(true);
            revokedToken.setExpiresAt(OffsetDateTime.now().plusDays(5));
            revokedToken.setRotatedAt(OffsetDateTime.now().minusSeconds(10));

            when(refreshTokenRepository.findByTokenHash(anyString()))
                    .thenReturn(Optional.of(revokedToken));
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(anyString())).thenReturn(null);

            assertThatThrownBy(() -> refreshTokenService.rotate("old-token"))
                    .isInstanceOf(RefreshTokenNotFoundException.class);
        }
    }

    // ─── Revocation ───────────────────────────────────────────────

    @Nested
    @DisplayName("Token Revocation")
    class TokenRevocation {

        @Test
        @DisplayName("revoke() marks token as revoked")
        void revoke_marksTokenRevoked() {
            RefreshToken token = new RefreshToken();
            token.setUserId(userId);
            token.setRevoked(false);

            when(refreshTokenRepository.findByTokenHash(anyString()))
                    .thenReturn(Optional.of(token));

            refreshTokenService.revoke("some-raw-token");

            assertThat(token.isRevoked()).isTrue();
            verify(refreshTokenRepository).save(token);
        }

        @Test
        @DisplayName("revoke() with unknown token throws exception")
        void revoke_unknownToken_throws() {
            when(refreshTokenRepository.findByTokenHash(anyString()))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> refreshTokenService.revoke("unknown-token"))
                    .isInstanceOf(RefreshTokenNotFoundException.class);
        }
    }
}
