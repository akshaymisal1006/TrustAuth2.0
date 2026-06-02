package com.trustauth.platform.mfa.service;

import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import com.trustauth.platform.common.exception.ConflictException;
import com.trustauth.platform.fido2.repository.Fido2CredentialRepository;
import com.trustauth.platform.mfa.config.TotpProperties;
import com.trustauth.platform.mfa.dto.TotpSetupResponse;
import com.trustauth.platform.mfa.entity.TotpSecret;
import com.trustauth.platform.mfa.exception.Fido2RequiredException;
import com.trustauth.platform.mfa.exception.TotpChallengeExpiredException;
import com.trustauth.platform.mfa.exception.TotpNotEnabledException;
import com.trustauth.platform.mfa.exception.TotpRateLimitException;
import com.trustauth.platform.mfa.exception.TotpVerificationException;
import com.trustauth.platform.mfa.repository.TotpSecretRepository;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for TotpService — covers setup, FIDO2 dependency checks,
 * challenge generation, TOTP code validation (with window offsets),
 * and rate limiting.
 */
@ExtendWith(MockitoExtension.class)
class TotpServiceTest {

    @Mock
    private TotpSecretRepository totpSecretRepository;

    @Mock
    private Fido2CredentialRepository fido2CredentialRepository;

    @Mock
    private TotpProperties totpProperties;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private TotpService totpService;

    private UUID userId;
    private String validAesKeyBase64;
    private TotpSecret totpSecret;
    private String mfaToken;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        // 32-byte AES key encoded in Base64
        validAesKeyBase64 = Base64.getEncoder().encodeToString("trustauth-dev-key-32bytes-long!!".getBytes());
        TenantContextHolder.setTenantId("test-tenant");
        
        mfaToken = UUID.randomUUID().toString();
        
        totpSecret = new TotpSecret();
        totpSecret.setUserId(userId);
        totpSecret.setEnabled(true);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    // ─── Setup ───────────────────────────────────────────────────

    @Nested
    @DisplayName("Setup MFA")
    class SetupMfa {

        @Test
        @DisplayName("Fails if FIDO2 is not configured first")
        void failsIfFido2NotConfigured() {
            when(fido2CredentialRepository.existsByUserIdAndIsRevokedFalse(userId)).thenReturn(false);

            assertThatThrownBy(() -> totpService.setup(userId, "user"))
                    .isInstanceOf(Fido2RequiredException.class);
        }

        @Test
        @DisplayName("Fails if TOTP is already enabled")
        void failsIfTotpAlreadyEnabled() {
            when(fido2CredentialRepository.existsByUserIdAndIsRevokedFalse(userId)).thenReturn(true);
            when(totpSecretRepository.existsByUserId(userId)).thenReturn(true);

            assertThatThrownBy(() -> totpService.setup(userId, "user"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("already enabled");
        }

        @Test
        @DisplayName("Generates secret and returns otpauth URI")
        void setupReturnsUriAndSavesSecret() {
            when(fido2CredentialRepository.existsByUserIdAndIsRevokedFalse(userId)).thenReturn(true);
            when(totpSecretRepository.existsByUserId(userId)).thenReturn(false);
            when(totpProperties.getEncryptionKey()).thenReturn(validAesKeyBase64);

            TotpSetupResponse response = totpService.setup(userId, "testuser");

            assertThat(response.getOtpauthUri()).contains("otpauth://totp/TrustAuth:testuser");
            assertThat(response.getRawSecret()).isNotBlank();
            
            verify(totpSecretRepository).save(any(TotpSecret.class));
        }
    }

    // ─── Verification ─────────────────────────────────────────────

    @Nested
    @DisplayName("Verify Challenge and Rate Limits")
    class VerifyChallenge {

        @Test
        @DisplayName("Rejects expired or invalid MFA token")
        void rejectsExpiredMfaToken() {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(anyString())).thenReturn(null);

            assertThatThrownBy(() -> totpService.verify("invalid-token", "123456"))
                    .isInstanceOf(TotpChallengeExpiredException.class);
        }

        @Test
        @DisplayName("Blocks verification after max attempts")
        void blocksAfterMaxAttempts() {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(contains("challenge"))).thenReturn(userId.toString());
            when(valueOperations.increment(contains("attempts"))).thenReturn(6L);
            when(totpProperties.getMaxAttempts()).thenReturn(5);

            assertThatThrownBy(() -> totpService.verify("some-token", "123456"))
                    .isInstanceOf(TotpRateLimitException.class);
        }

        @Test
        @DisplayName("Valid code succeeds and clears challenge")
        void validCodeSucceeds() throws Exception {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(contains("challenge"))).thenReturn(userId.toString());
            when(valueOperations.increment(contains("attempts"))).thenReturn(1L);
            when(totpProperties.getMaxAttempts()).thenReturn(5);
            when(totpProperties.getEncryptionKey()).thenReturn(validAesKeyBase64);
            when(totpProperties.getWindowSize()).thenReturn(1);
            
            // Generate a valid TOTP secret and encrypt it using the AES key
            KeyGenerator keyGenerator = KeyGenerator.getInstance(TimeBasedOneTimePasswordGenerator.TOTP_ALGORITHM_HMAC_SHA1);
            keyGenerator.init(160);
            SecretKey secretKey = keyGenerator.generateKey();
            String rawSecret = new Base32().encodeToString(secretKey.getEncoded());
            
            // We need a valid encrypted secret here to mock the DB, but instead of complex AES encryption mirroring, 
            // we mock the DB but the decrypt logic is private in the service, so we must actually encrypt it or reflection mock it.
            // A simpler way is to run a real encrypt call using Java reflection, or just mock the repository 
            // after calling the service setup to get a valid saved entity. Let's do the latter.
            
            when(fido2CredentialRepository.existsByUserIdAndIsRevokedFalse(userId)).thenReturn(true);
            when(totpSecretRepository.existsByUserId(userId)).thenReturn(false);
            
            ArgumentCaptor<TotpSecret> captor = ArgumentCaptor.forClass(TotpSecret.class);
            
            TotpSetupResponse setupResponse = totpService.setup(userId, "user");
            verify(totpSecretRepository).save(captor.capture());
            TotpSecret savedSecret = captor.getValue();
            savedSecret.setEnabled(true);
            
            when(totpSecretRepository.findByUserId(userId)).thenReturn(Optional.of(savedSecret));
            
            // Generate valid code
            byte[] secretBytes = new Base32().decode(setupResponse.getRawSecret());
            SecretKey spec = new SecretKeySpec(secretBytes, "HmacSHA1");
            TimeBasedOneTimePasswordGenerator totp = new TimeBasedOneTimePasswordGenerator(
                    Duration.ofSeconds(30), 6, TimeBasedOneTimePasswordGenerator.TOTP_ALGORITHM_HMAC_SHA1);
            int code = totp.generateOneTimePassword(spec, Instant.now());
            
            TotpService.TotpVerifyResult result = totpService.verify("some-token", String.format("%06d", code));
            
            assertThat(result.success()).isTrue();
            verify(redisTemplate).delete(contains("challenge"));
            verify(redisTemplate).delete(contains("attempts"));
        }
        
        @Test
        @DisplayName("Invalid code returns failure but keeps challenge active")
        void invalidCodeFails() throws Exception {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(contains("challenge"))).thenReturn(userId.toString());
            when(valueOperations.increment(contains("attempts"))).thenReturn(2L);
            when(totpProperties.getMaxAttempts()).thenReturn(5);
            when(totpProperties.getEncryptionKey()).thenReturn(validAesKeyBase64);
            when(totpProperties.getWindowSize()).thenReturn(1);
            
            when(fido2CredentialRepository.existsByUserIdAndIsRevokedFalse(userId)).thenReturn(true);
            
            ArgumentCaptor<TotpSecret> captor = ArgumentCaptor.forClass(TotpSecret.class);
            TotpSetupResponse setupResponse = totpService.setup(userId, "user");
            verify(totpSecretRepository).save(captor.capture());
            TotpSecret savedSecret = captor.getValue();
            savedSecret.setEnabled(true);
            
            when(totpSecretRepository.findByUserId(userId)).thenReturn(Optional.of(savedSecret));
            
            TotpService.TotpVerifyResult result = totpService.verify("some-token", "000000"); // Invalid code
            
            assertThat(result.success()).isFalse();
            verify(redisTemplate, never()).delete(contains("challenge"));
        }
    }
}
