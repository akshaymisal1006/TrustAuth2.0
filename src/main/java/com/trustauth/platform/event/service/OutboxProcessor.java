package com.trustauth.platform.event.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.common.tenant.config.TenantDataSourceRouter;
import com.trustauth.platform.event.dto.AuthEvent;
import com.trustauth.platform.event.entity.OutboxEvent;
import com.trustauth.platform.event.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;

// TrustAuth | Module: event | Phase 4
// Transactional Outbox Pattern
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxProcessor {

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, AuthEvent> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final TenantDataSourceRouter tenantDataSourceRouter;

    @Scheduled(fixedDelay = 5000) // Run every 5 seconds
    public void processOutboxEvents() {
        for (Object tenantKey : tenantDataSourceRouter.getActiveTenants().keySet()) {
            String tenantId = (String) tenantKey;
            try {
                TenantContextHolder.setTenantId(tenantId);
                processTenantOutboxEvents(tenantId);
            } catch (Exception e) {
                log.error("Error processing outbox events for tenant {}", tenantId, e);
            } finally {
                TenantContextHolder.clear();
            }
        }
    }

    private static final int MAX_RETRIES = 5;

    private void processTenantOutboxEvents(String tenantId) {
        List<OutboxEvent> pendingEvents = outboxEventRepository.findByStatusOrderByCreatedAtAsc("PENDING");
        
        if (pendingEvents.isEmpty()) {
            return;
        }

        log.debug("Found {} pending outbox events for tenant {}", pendingEvents.size(), tenantId);

        for (OutboxEvent event : pendingEvents) {
            try {
                AuthEvent payload = objectMapper.readValue(event.getPayload(), AuthEvent.class);
                
                kafkaTemplate.send(event.getTopic(), event.getPartitionKey(), payload).get();
                
                event.setStatus("PROCESSED");
                event.setProcessedAt(OffsetDateTime.now());
                outboxEventRepository.save(event);
                
                log.debug("Processed outbox event id={} for tenant {}", event.getId(), tenantId);
            } catch (Exception e) {
                int retries = event.getRetryCount() + 1;
                event.setRetryCount(retries);
                log.error("Failed to process outbox event id={} for tenant {} (retry {}/{})",
                        event.getId(), tenantId, retries, MAX_RETRIES, e);
                if (retries >= MAX_RETRIES) {
                    event.setStatus("FAILED");
                    log.warn("Outbox event id={} marked FAILED after {} retries", event.getId(), MAX_RETRIES);
                }
                outboxEventRepository.save(event);
                // Continue with next event — one failure must NOT stall the queue
            }
        }
    }
}
