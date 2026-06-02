package com.trustauth.platform.common.health;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

// TrustAuth | Module: common.health | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_11_OBSERVABILITY.md
@Component
@RequiredArgsConstructor
@Slf4j
public class KafkaHealthIndicator implements HealthIndicator {

    private final KafkaTemplate<String, ?> kafkaTemplate;

    @Override
    public Health health() {
        try {
            var metadata = kafkaTemplate.metrics();
            if (metadata != null && !metadata.isEmpty()) {
                return Health.up()
                        .withDetail("producerMetrics", metadata.size())
                        .build();
            }
            return Health.down()
                    .withDetail("reason", "No producer metrics available")
                    .build();
        } catch (Exception e) {
            log.warn("Kafka health check failed", e);
            return Health.down()
                    .withDetail("error", e.getMessage())
                    .build();
        }
    }
}
