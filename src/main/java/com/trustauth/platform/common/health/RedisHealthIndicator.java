package com.trustauth.platform.common.health;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

// TrustAuth | Module: common.health | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_11_OBSERVABILITY.md
@Component
@RequiredArgsConstructor
@Slf4j
public class RedisHealthIndicator implements HealthIndicator {

    private final StringRedisTemplate redisTemplate;

    @Override
    public Health health() {
        long start = System.nanoTime();
        try (var conn = redisTemplate.getConnectionFactory().getConnection()) {
            String pong = conn.ping();
            long millis = (System.nanoTime() - start) / 1_000_000;
            if (pong != null && pong.toUpperCase().contains("PONG")) {
                return Health.up()
                        .withDetail("latencyMs", millis)
                        .build();
            }
            return Health.down()
                    .withDetail("latencyMs", millis)
                    .withDetail("reason", "Unexpected ping response: " + pong)
                    .build();
        } catch (Exception e) {
            long millis = (System.nanoTime() - start) / 1_000_000;
            log.warn("Redis health check failed after {}ms", millis, e);
            return Health.down()
                    .withDetail("latencyMs", millis)
                    .withDetail("error", e.getMessage())
                    .build();
        }
    }
}
