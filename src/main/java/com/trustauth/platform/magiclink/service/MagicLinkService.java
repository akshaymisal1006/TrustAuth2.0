package com.trustauth.platform.magiclink.service;

import com.trustauth.platform.auth.service.AuthService;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class MagicLinkService {

    private final UserRepository userRepository;
    private final StringRedisTemplate redisTemplate;
    private final EmailService emailService;
    private final AuthService authService;

    @Value("${trustauth.magic-link.ttl-minutes:15}")
    private long ttlMinutes;

    @Value("${trustauth.magic-link.base-url}")
    private String baseUrl;

    private static final String KEY_PREFIX = "magic:link:";

    public void sendMagicLink(String email) {
        String tenantId = TenantContextHolder.getTenantIdOrNull();

        userRepository.findByEmail(email).ifPresent(user -> {
            String token = generateToken();
            String redisKey = KEY_PREFIX + token;
            String value = user.getId() + ":" + email + ":" + (tenantId != null ? tenantId : "system");

            redisTemplate.opsForValue().set(redisKey, value, Duration.ofMinutes(ttlMinutes));

            String magicUrl = baseUrl + "/auth/magic?token=" + token;
            emailService.sendMagicLink(email, user.getUsername(), magicUrl, ttlMinutes);

            log.info("Magic link sent for userId={} tenantId={}", user.getId(), tenantId);
        });
    }

    public String verifyToken(String token) {
        String redisKey = KEY_PREFIX + token;

        String value = redisTemplate.opsForValue().getAndDelete(redisKey);
        if (value == null) {
            throw new IllegalArgumentException("Magic link is invalid or has expired");
        }

        String[] parts = value.split(":");
        UUID userId = UUID.fromString(parts[0]);

        return authService.issueSetupToken(userId);
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
