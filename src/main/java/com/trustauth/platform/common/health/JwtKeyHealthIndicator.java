package com.trustauth.platform.common.health;

import com.trustauth.platform.auth.service.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

import java.util.UUID;
// TrustAuth | Module: common.health | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_11_OBSERVABILITY.md
@Component
@Slf4j
public class JwtKeyHealthIndicator implements HealthIndicator {

    private final JwtService jwtService;

    public JwtKeyHealthIndicator(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public Health health() {
        try {
            // Sign a test token then verify it — proves keys load correctly
            String testToken = jwtService.sign(
                UUID.randomUUID(),
                "health-check-user",
                "USER"
            );
            jwtService.verify(testToken);
            return Health.up()
                .withDetail("keyAlgorithm", "RS256")
                .withDetail("status", "RSA key pair loaded and functional")
                .build();
        } catch (Exception e) {
            log.warn("JWT key health check failed", e);
            return Health.down()
                .withDetail("error", e.getMessage())
                .build();
        }
    }
}
