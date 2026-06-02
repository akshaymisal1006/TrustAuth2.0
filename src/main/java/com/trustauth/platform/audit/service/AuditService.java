package com.trustauth.platform.audit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.trustauth.platform.audit.dto.AuditEventDto;
import com.trustauth.platform.audit.entity.AuditEvent;
import com.trustauth.platform.audit.repository.AuditEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private final AuditEventRepository auditEventRepository;
    private final ObjectMapper objectMapper;

    public Page<AuditEventDto> findAuditEvents(UUID userId,
                                               String eventType,
                                               OffsetDateTime from,
                                               OffsetDateTime to,
                                               String keyword,
                                               int page,
                                               int size) {
        Page<AuditEvent> events = auditEventRepository.findWithFilters(
                userId, eventType, from, to, keyword, PageRequest.of(page, size));
        return events.map(this::toDto);
    }

    private AuditEventDto toDto(AuditEvent event) {
        Object payloadObj = null;
        if (event.getPayload() != null) {
            try {
                payloadObj = objectMapper.readValue(event.getPayload(), Object.class);
            } catch (Exception e) {
                log.warn("Failed to deserialize audit payload for id={}", event.getId(), e);
                payloadObj = event.getPayload();
            }
        }
        return AuditEventDto.builder()
                .id(event.getId())
                .eventType(event.getEventType())
                .userId(event.getUserId())
                .correlationId(event.getCorrelationId())
                .ipAddress(event.getIpAddress())
                .payload(payloadObj)
                .createdAt(event.getCreatedAt())
                .build();
    }
}
