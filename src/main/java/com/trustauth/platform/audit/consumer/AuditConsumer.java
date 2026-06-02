package com.trustauth.platform.audit.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.trustauth.platform.audit.entity.AuditEvent;
import com.trustauth.platform.audit.repository.AuditEventRepository;
import com.trustauth.platform.event.dto.AuthEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@Slf4j
@RequiredArgsConstructor
public class AuditConsumer {

    private final AuditEventRepository auditEventRepository;
    private final ObjectMapper objectMapper;

    @RetryableTopic(
        attempts = "3",
        backoff = @org.springframework.retry.annotation.Backoff(delay = 1000, multiplier = 2),
        dltTopicSuffix = ".DLT",
        topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
        autoCreateTopics = "false"
    )
    @KafkaListener(
        topics = {"auth.events", "tenant.lifecycle", "credential.events", "security.alerts"},
        groupId = "audit-service-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void consume(AuthEvent event) {
        try {
            String correlationId = event.correlationId();

            if (correlationId != null && auditEventRepository.existsByCorrelationId(correlationId)) {
                log.debug("Duplicate event skipped correlationId={}", correlationId);
                return;
            }

            String eventType = extractEventType(event.type());

            UUID userId = null;
            Object userIdObj = event.data().get("userId");
            if (userIdObj != null) {
                userId = UUID.fromString(userIdObj.toString());
            }

            String ipAddress = null;
            Object ipAddressObj = event.data().get("ipAddress");
            if (ipAddressObj != null) {
                ipAddress = ipAddressObj.toString();
            }

            String payload = objectMapper.writeValueAsString(event.data());

            AuditEvent auditEvent = new AuditEvent();
            auditEvent.setEventType(eventType);
            auditEvent.setUserId(userId);
            auditEvent.setCorrelationId(correlationId);
            auditEvent.setIpAddress(ipAddress);
            auditEvent.setTenantId(event.tenantId() != null ? event.tenantId() : "system");
            auditEvent.setPayload(payload);

            auditEventRepository.save(auditEvent);

            log.debug("Audit event persisted type={} correlationId={}", eventType, correlationId);
        } catch (Exception e) {
            log.error("Failed to process audit event correlationId={}",
                    event != null ? event.correlationId() : "null", e);
        }
    }

    private String extractEventType(String cloudEventType) {
        if (cloudEventType == null) {
            return "UNKNOWN";
        }
        String[] parts = cloudEventType.split("\\.");
        if (parts.length < 2) {
            return cloudEventType.toUpperCase();
        }
        String secondLast = parts[parts.length - 2];
        String last = parts[parts.length - 1];
        return (secondLast + "_" + last).toUpperCase();
    }

    /**
     * Dead Letter Topic handler — called when a message exhausts all retries.
     *
     * Logs full diagnostic context without logging PII payload.
     * Operations team can inspect the DLT topic to investigate and replay if needed.
     */
    @DltHandler
    public void handleDlt(
            AuthEvent event,
            @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset,
            @Header(KafkaHeaders.EXCEPTION_MESSAGE) String errorMessage) {

        String correlationId = event != null ? event.correlationId() : "unknown";
        String tenantId = event != null ? event.tenantId() : "unknown";
        String eventType = event != null ? event.type() : "unknown";

        log.error(
            "AUDIT DLT: Message moved to dead letter topic. " +
            "topic={} partition={} offset={} correlationId={} tenantId={} eventType={} error={}",
            topic, partition, offset, correlationId, tenantId, eventType, errorMessage
        );
        // NOTE: DO NOT log event.data() — may contain PII (userId, ipAddress)
    }
}
