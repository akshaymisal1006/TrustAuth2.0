package com.trustauth.platform.auth.service;

import com.trustauth.platform.auth.entity.RefreshToken;
import com.trustauth.platform.auth.exception.RefreshTokenNotFoundException;
import com.trustauth.platform.auth.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.trustauth.platform.common.tenant.TenantKeyPrefix;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

// TrustAuth | Module: auth | Day: 5
// Tool: Kimi K2.6 | Spec: TECH_SPEC_07_AUTH.md
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final StringRedisTemplate redisTemplate;

    private static final Duration GRACE_WINDOW = Duration.ofSeconds(30);

    @Transactional
    public String issue(UUID userId) {
        String raw = UUID.randomUUID().toString();
        String hash = hash(raw);
        RefreshToken token = new RefreshToken();
        token.setUserId(userId);
        token.setTokenHash(hash);
        token.setExpiresAt(OffsetDateTime.now().plusDays(7));
        token.setRevoked(false);
        refreshTokenRepository.save(token);
        return raw;
    }

    public record RotateResult(String rawToken, UUID userId) {}

    @Transactional
    public RotateResult rotate(String rawToken) {
        String hash = hash(rawToken);
        RefreshToken token = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new RefreshTokenNotFoundException(
                        "Refresh token not found", "auth/refresh-token-invalid"));

        if (token.getExpiresAt().isBefore(OffsetDateTime.now())) {
            throw new RefreshTokenNotFoundException(
                    "Refresh token has expired", "auth/refresh-token-invalid");
        }

        if (!token.isRevoked()) {
            token.setRevoked(true);
            token.setRotatedAt(OffsetDateTime.now());
            String replacement = issue(token.getUserId());
            token.setReplacementTokenHash(hash(replacement));
            refreshTokenRepository.save(token);
            // Cache raw replacement token in Redis for grace-window parallel requests
            redisTemplate.opsForValue().set(TenantKeyPrefix.key("refresh", "grace", hash), replacement, GRACE_WINDOW);
            return new RotateResult(replacement, token.getUserId());
        }

        // Token already revoked — check grace period (30 seconds)
        if (token.getRotatedAt() != null
                && token.getRotatedAt().plusSeconds(30).isAfter(OffsetDateTime.now())) {
            // Within grace window: return the same replacement token for parallel requests
            String cachedReplacement = redisTemplate.opsForValue().get(TenantKeyPrefix.key("refresh", "grace", hash));
            if (cachedReplacement != null) {
                return new RotateResult(cachedReplacement, token.getUserId());
            }
            // Grace window expired or cache missed — do not issue new token
            throw new RefreshTokenNotFoundException(
                    "Refresh token has been revoked", "auth/refresh-token-invalid");
        }

        throw new RefreshTokenNotFoundException(
                "Refresh token has been revoked", "auth/refresh-token-invalid");
    }

    public UUID findUserIdByRawToken(String rawToken) {
        String hash = hash(rawToken);
        return refreshTokenRepository.findByTokenHash(hash)
                .map(RefreshToken::getUserId)
                .orElseThrow(() -> new RefreshTokenNotFoundException(
                        "Refresh token not found", "auth/refresh-token-invalid"));
    }

    @Transactional
    public void revoke(String rawToken) {
        String hash = hash(rawToken);
        RefreshToken token = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new RefreshTokenNotFoundException(
                        "Refresh token not found", "auth/refresh-token-invalid"));
        token.setRevoked(true);
        refreshTokenRepository.save(token);
    }

    private String hash(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encoded = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(encoded);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
