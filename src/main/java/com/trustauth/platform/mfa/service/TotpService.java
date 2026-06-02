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
import com.trustauth.platform.common.tenant.TenantKeyPrefix;
import com.trustauth.platform.event.service.AuthEventPublisher;
import com.trustauth.platform.user.exception.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.binary.Base32;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
@Slf4j
@Service
@RequiredArgsConstructor
public class TotpService {

    private final TotpSecretRepository totpSecretRepository;
    private final Fido2CredentialRepository fido2CredentialRepository;
    private final TotpProperties totpProperties;
    private final StringRedisTemplate redisTemplate;
    private final AuthEventPublisher eventPublisher;

    @Transactional
    public TotpSetupResponse setup(UUID userId, String username) {
        if (!fido2CredentialRepository.existsByUserIdAndIsRevokedFalse(userId)) {
            throw new Fido2RequiredException();
        }

        if (totpSecretRepository.existsByUserId(userId)) {
            throw new ConflictException("TOTP is already enabled for this user", "mfa/already-enabled");
        }

        try {
            KeyGenerator keyGenerator = KeyGenerator.getInstance(TimeBasedOneTimePasswordGenerator.TOTP_ALGORITHM_HMAC_SHA1);
            keyGenerator.init(160); // 20 bytes = 160 bits
            SecretKey secretKey = keyGenerator.generateKey();

            Base32 base32 = new Base32();
            String rawSecret = base32.encodeToString(secretKey.getEncoded());

            String encryptedSecret = encrypt(rawSecret);

            TotpSecret totpSecret = new TotpSecret();
            totpSecret.setUserId(userId);
            totpSecret.setEncryptedSecret(encryptedSecret);
            totpSecret.setEnabled(false);
            totpSecretRepository.save(totpSecret);

            String otpauthUri = String.format(
                    "otpauth://totp/TrustAuth:%s?secret=%s&issuer=TrustAuth&algorithm=SHA1&digits=6&period=30",
                    username, rawSecret
            );

            return TotpSetupResponse.builder()
                    .rawSecret(rawSecret)
                    .otpauthUri(otpauthUri)
                    .message("Scan the QR code with your authenticator app, then call verify-setup")
                    .build();

        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("Failed to generate TOTP secret", e);
        }
    }

    @Transactional
    public void verifySetup(UUID userId, String code) {
        TotpSecret totpSecret = totpSecretRepository.findByUserId(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found or TOTP not setup", "user/not-found"));

        String rawSecret = decrypt(totpSecret.getEncryptedSecret());
        if (isValidCode(rawSecret, code)) {
            totpSecret.setEnabled(true);
            totpSecret.setVerifiedAt(OffsetDateTime.now());
            totpSecretRepository.save(totpSecret);
            eventPublisher.publishTotpEnrolled(userId.toString());
        } else {
            throw new TotpVerificationException();
        }
    }

    public String generateChallenge(UUID userId) {
        TotpSecret totpSecret = totpSecretRepository.findByUserId(userId)
                .orElseThrow(TotpNotEnabledException::new);

        if (!totpSecret.isEnabled()) {
            throw new TotpNotEnabledException();
        }

        String mfaToken = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(
                TenantKeyPrefix.key("mfa", "challenge", mfaToken),
                userId.toString(),
                Duration.ofMinutes(totpProperties.getChallengeTtlMinutes())
        );

        return mfaToken;
    }

    public record TotpVerifyResult(UUID userId, boolean success, int attempts) {}

    public TotpVerifyResult verify(String mfaToken, String code) {
        String userIdStr = redisTemplate.opsForValue().get(TenantKeyPrefix.key("mfa", "challenge", mfaToken));
        if (userIdStr == null) {
            throw new TotpChallengeExpiredException();
        }

        UUID userId = UUID.fromString(userIdStr);

        String attemptsKey = TenantKeyPrefix.key("mfa", "attempts", mfaToken);
        Long current = redisTemplate.opsForValue().increment(attemptsKey);
        if (current != null && current == 1) {
            redisTemplate.expire(attemptsKey, Duration.ofMinutes(totpProperties.getAttemptTtlMinutes()));
        }
        if (current != null && current > totpProperties.getMaxAttempts()) {
            throw new TotpRateLimitException();
        }

        TotpSecret totpSecret = totpSecretRepository.findByUserId(userId)
                .orElseThrow(TotpNotEnabledException::new);

        String rawSecret = decrypt(totpSecret.getEncryptedSecret());
        int attempts = current != null ? current.intValue() : 1;
        if (isValidCode(rawSecret, code)) {
            redisTemplate.delete(TenantKeyPrefix.key("mfa", "challenge", mfaToken));
            redisTemplate.delete(attemptsKey);
            return new TotpVerifyResult(userId, true, attempts);
        } else {
            return new TotpVerifyResult(userId, false, attempts);
        }
    }

    private boolean isValidCode(String rawSecret, String code) {
        try {
            TimeBasedOneTimePasswordGenerator totp = new TimeBasedOneTimePasswordGenerator(
                    Duration.ofSeconds(30),
                    6,
                    TimeBasedOneTimePasswordGenerator.TOTP_ALGORITHM_HMAC_SHA1
            );

            Base32 base32 = new Base32();
            byte[] secretBytes = base32.decode(rawSecret);
            SecretKey secretKey = new SecretKeySpec(secretBytes, "HmacSHA1");

            Instant now = Instant.now();
            int submittedCode = Integer.parseInt(code);

            for (int windowOffset = -totpProperties.getWindowSize(); windowOffset <= totpProperties.getWindowSize(); windowOffset++) {
                Instant checkTime = now.plus(Duration.ofSeconds(30L * windowOffset));
                int expectedCode = totp.generateOneTimePassword(secretKey, checkTime);
                if (expectedCode == submittedCode) {
                    return true;
                }
            }
            return false;
        } catch (InvalidKeyException e) {
            throw new RuntimeException("Invalid TOTP key", e);
        }
    }

    private String encrypt(String rawSecret) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(totpProperties.getEncryptionKey());
            SecretKeySpec aesKey = new SecretKeySpec(keyBytes, "AES");

            byte[] iv = new byte[12]; // GCM recommended IV size is 12 bytes
            new SecureRandom().nextBytes(iv);
            GCMParameterSpec gcmSpec = new GCMParameterSpec(128, iv); // 128-bit auth tag

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, gcmSpec);
            byte[] encrypted = cipher.doFinal(rawSecret.getBytes(StandardCharsets.UTF_8));

            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);

            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            throw new RuntimeException("AES encryption failed", e);
        }
    }

    @Transactional
    public void unenroll(UUID userId) {
        TotpSecret totpSecret = totpSecretRepository.findByUserId(userId)
                .orElseThrow(TotpNotEnabledException::new);
        totpSecretRepository.delete(totpSecret);
        eventPublisher.publishTotpUnenrolled(userId.toString());
    }

    private String decrypt(String encryptedSecret) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(totpProperties.getEncryptionKey());
            SecretKeySpec aesKey = new SecretKeySpec(keyBytes, "AES");

            byte[] combined = Base64.getDecoder().decode(encryptedSecret);

            byte[] iv = new byte[12];
            byte[] ciphertext = new byte[combined.length - 12];
            System.arraycopy(combined, 0, iv, 0, 12);
            System.arraycopy(combined, 12, ciphertext, 0, ciphertext.length);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            GCMParameterSpec gcmSpec = new GCMParameterSpec(128, iv);
            cipher.init(Cipher.DECRYPT_MODE, aesKey, gcmSpec);
            byte[] decrypted = cipher.doFinal(ciphertext);

            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("AES decryption failed", e);
        }
    }
}
