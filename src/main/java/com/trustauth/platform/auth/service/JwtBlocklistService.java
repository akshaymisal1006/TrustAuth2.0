package com.trustauth.platform.auth.service;

import com.trustauth.platform.common.tenant.TenantKeyPrefix;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

// TrustAuth | Module: auth | Phase 2 + Phase 3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_13_SECURITY_HARDENING.md
@Service
@RequiredArgsConstructor
public class JwtBlocklistService {

    private final StringRedisTemplate redisTemplate;

    public void block(String jwtId, long remainingTtlSeconds) {
        redisTemplate.opsForValue().set(
                TenantKeyPrefix.key("jwt", "blocked", jwtId),
                "1",
                Duration.ofSeconds(remainingTtlSeconds)
        );
    }

    public boolean isBlocked(String jwtId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(TenantKeyPrefix.key("jwt", "blocked", jwtId)));
    }
}
