package com.trustauth.platform.integration;

// TrustAuth | Module: audit | Spec: TECH_SPEC_30_AUDIT_P0_TESTS.md
import com.trustauth.platform.audit.entity.AuditEvent;
import com.trustauth.platform.audit.repository.AuditEventRepository;
import com.trustauth.platform.event.dto.AuthEvent;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("test")
@EmbeddedKafka(
    partitions = 1,
    topics = {"auth.events", "tenant.lifecycle", "credential.events", "security.alerts"}
)
@DirtiesContext
class AuditConsumerIntegrationTest {

    @Autowired
    private KafkaTemplate<String, AuthEvent> kafkaTemplate;

    @Autowired
    private AuditEventRepository auditEventRepository;

    private AuthEvent buildEvent(String correlationId) {
        return new AuthEvent(
            "1.0",
            "com.trustauth.login.success",
            "/api/v1/fido2/login/verify",
            UUID.randomUUID().toString(),
            OffsetDateTime.now(),
            correlationId,
            "client_alpha",
            Map.of("userId", UUID.randomUUID().toString(), "ipAddress", "1.2.3.4")
        );
    }

    @Test
    void publishToKafka_auditConsumerPersistsToDb() {
        String correlationId = UUID.randomUUID().toString();
        AuthEvent event = buildEvent(correlationId);

        kafkaTemplate.send("auth.events", correlationId, event);

        // Wait up to 10 seconds for consumer to process
        await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> {
            boolean exists = auditEventRepository.existsByCorrelationId(correlationId);
            assertThat(exists).isTrue();
        });
    }

    @Test
    void publishDuplicate_idempotentConsumer_persistsOnlyOnce() throws InterruptedException {
        String correlationId = UUID.randomUUID().toString();
        AuthEvent event = buildEvent(correlationId);

        kafkaTemplate.send("auth.events", correlationId, event);
        kafkaTemplate.send("auth.events", correlationId, event); // duplicate

        await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> {
            long count = auditEventRepository.count();
            // Only one record for this correlationId
            assertThat(auditEventRepository.existsByCorrelationId(correlationId)).isTrue();
        });

        // Extra wait to ensure duplicate is not saved
        TimeUnit.SECONDS.sleep(2);
        long countAfterDelay = auditEventRepository.findAll().stream()
            .filter(e -> correlationId.equals(e.getCorrelationId()))
            .count();
        assertThat(countAfterDelay).isEqualTo(1);
    }
}
