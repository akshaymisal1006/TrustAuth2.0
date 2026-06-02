package com.trustauth.platform.audit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.trustauth.platform.audit.dto.AuditEventDto;
import com.trustauth.platform.audit.entity.AuditEvent;
import com.trustauth.platform.audit.repository.AuditEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

// TrustAuth | Module: audit | Spec: TECH_SPEC_30_AUDIT_P0_TESTS.md
// NOTE: ObjectMapper is NOT mocked — JDK 24 inline mocks cannot subclass ObjectMapper.
// A real ObjectMapper is used for all tests. Malformed-payload test uses genuinely
// invalid JSON to trigger natural parse failure without any mocking.
@ExtendWith(MockitoExtension.class)
class AuditServiceTest {

    @Mock
    private AuditEventRepository auditEventRepository;

    // Real ObjectMapper — no Mockito involvement (JDK 24 compatibility)
    private final ObjectMapper objectMapper = new ObjectMapper();

    private AuditService auditService;

    @BeforeEach
    void setUp() {
        auditService = new AuditService(auditEventRepository, objectMapper);
    }

    private AuditEvent buildEntity() {
        AuditEvent e = new AuditEvent();
        e.setEventType("LOGIN_SUCCESS");
        e.setUserId(UUID.randomUUID());
        e.setCorrelationId("corr-123");
        e.setIpAddress("10.0.0.1");
        e.setTenantId("client_alpha");
        e.setPayload("{\"riskScore\":10}");
        return e;
    }

    // ─── TEST 1: Returns paginated DTOs correctly mapped ─────────────────────
    // Real ObjectMapper parses '{"riskScore":10}' successfully.

    @Test
    void findAuditEvents_returnsPagedDto() {
        AuditEvent entity = buildEntity();
        Page<AuditEvent> page = new PageImpl<>(List.of(entity), PageRequest.of(0, 20), 1);
        when(auditEventRepository.findWithFilters(any(), any(), any(), any(), any(), any()))
            .thenReturn(page);

        Page<AuditEventDto> result = auditService.findAuditEvents(null, null, null, null, null, 0, 20);

        assertThat(result.getTotalElements()).isEqualTo(1);
        AuditEventDto dto = result.getContent().get(0);
        assertThat(dto.getEventType()).isEqualTo("LOGIN_SUCCESS");
        assertThat(dto.getIpAddress()).isEqualTo("10.0.0.1");
        assertThat(dto.getCorrelationId()).isEqualTo("corr-123");
        // Payload is parsed to a Map by real ObjectMapper
        assertThat(dto.getPayload()).isNotNull();
    }

    // ─── TEST 2: Malformed payload → falls back to raw string ────────────────
    // Real ObjectMapper naturally throws on this genuinely-invalid JSON string.

    @Test
    void findAuditEvents_malformedPayload_returnsRawString() {
        AuditEvent entity = buildEntity();
        // This IS genuinely invalid JSON — real ObjectMapper will throw, no mocking needed
        entity.setPayload("not-valid-json{{{{");
        Page<AuditEvent> page = new PageImpl<>(List.of(entity), PageRequest.of(0, 20), 1);
        when(auditEventRepository.findWithFilters(any(), any(), any(), any(), any(), any()))
            .thenReturn(page);

        Page<AuditEventDto> result = auditService.findAuditEvents(null, null, null, null, null, 0, 20);

        // Falls back to raw payload string — must not throw
        assertThat(result.getContent().get(0).getPayload()).isEqualTo("not-valid-json{{{{");
    }

    // ─── TEST 3: Null payload entity → DTO payload is null ───────────────────

    @Test
    void findAuditEvents_nullPayload_dtoPayloadIsNull() {
        AuditEvent entity = buildEntity();
        entity.setPayload(null);
        Page<AuditEvent> page = new PageImpl<>(List.of(entity), PageRequest.of(0, 20), 1);
        when(auditEventRepository.findWithFilters(any(), any(), any(), any(), any(), any()))
            .thenReturn(page);

        Page<AuditEventDto> result = auditService.findAuditEvents(null, null, null, null, null, 0, 20);

        assertThat(result.getContent().get(0).getPayload()).isNull();
    }

    // ─── TEST 4: Empty result set → empty page returned ──────────────────────

    @Test
    void findAuditEvents_noResults_returnsEmptyPage() {
        Page<AuditEvent> emptyPage = new PageImpl<>(List.of(), PageRequest.of(0, 20), 0);
        when(auditEventRepository.findWithFilters(any(), any(), any(), any(), any(), any()))
            .thenReturn(emptyPage);

        Page<AuditEventDto> result = auditService.findAuditEvents(null, null, null, null, null, 0, 20);

        assertThat(result.getTotalElements()).isEqualTo(0);
        assertThat(result.getContent()).isEmpty();
    }
}
