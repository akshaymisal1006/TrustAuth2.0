package com.trustauth.platform.audit.consumer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.trustauth.platform.audit.entity.AuditEvent;
import com.trustauth.platform.audit.repository.AuditEventRepository;
import com.trustauth.platform.event.dto.AuthEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

// TrustAuth | Module: audit | Spec: TECH_SPEC_30_AUDIT_P0_TESTS.md
// NOTE: ObjectMapper is NOT mocked — JDK 24 inline mocks cannot subclass ObjectMapper.
// Use a real ObjectMapper instance injected via constructor. For failure scenarios,
// inject a custom anonymous subclass that throws on demand.
@ExtendWith(MockitoExtension.class)
class AuditConsumerTest {

    @Mock
    private AuditEventRepository auditEventRepository;

    // Real ObjectMapper — no Mockito involvement (JDK 24 compatibility)
    private final ObjectMapper objectMapper = new ObjectMapper();

    private AuditConsumer auditConsumer;

    private static final String CORRELATION_ID = UUID.randomUUID().toString();
    private static final String TENANT_ID = "client_alpha";
    private static final UUID USER_ID = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        auditConsumer = new AuditConsumer(auditEventRepository, objectMapper);
    }

    private AuthEvent buildEvent(String type, String correlationId) {
        return new AuthEvent(
            "1.0",
            type,
            "/test/source",
            UUID.randomUUID().toString(),
            OffsetDateTime.now(),
            correlationId,
            TENANT_ID,
            Map.of(
                "userId", USER_ID.toString(),
                "ipAddress", "192.168.1.1",
                "riskScore", 10
            )
        );
    }

    // ─── TEST 1: Normal happy path ───────────────────────────────────────────

    @Test
    void consume_validEvent_persistsAuditRecord() {
        // Arrange
        AuthEvent event = buildEvent("com.trustauth.login.success", CORRELATION_ID);
        when(auditEventRepository.existsByCorrelationId(CORRELATION_ID)).thenReturn(false);

        // Act
        auditConsumer.consume(event);

        // Assert — one save called with correct fields
        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditEventRepository, times(1)).save(captor.capture());

        AuditEvent saved = captor.getValue();
        assertThat(saved.getEventType()).isEqualTo("LOGIN_SUCCESS");
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getIpAddress()).isEqualTo("192.168.1.1");
        assertThat(saved.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(saved.getCorrelationId()).isEqualTo(CORRELATION_ID);
    }

    // ─── TEST 2: Idempotency — duplicate correlationId skipped ───────────────

    @Test
    void consume_duplicateCorrelationId_skipsWithoutSave() {
        // Arrange
        AuthEvent event = buildEvent("com.trustauth.login.success", CORRELATION_ID);
        when(auditEventRepository.existsByCorrelationId(CORRELATION_ID)).thenReturn(true);

        // Act
        auditConsumer.consume(event);

        // Assert — save is NEVER called
        verify(auditEventRepository, never()).save(any());
    }

    // ─── TEST 3: Null correlationId — still persists (no dedup check) ────────

    @Test
    void consume_nullCorrelationId_stillPersists() {
        // Arrange — correlationId is null → dedup check must be skipped
        AuthEvent event = buildEvent("com.trustauth.login.failure", null);

        // Act
        auditConsumer.consume(event);

        // Assert
        verify(auditEventRepository, never()).existsByCorrelationId(any());
        verify(auditEventRepository, times(1)).save(any());
    }

    // ─── TEST 4: eventType extraction — CloudEvents format → enum-style ──────

    @Test
    void consume_cloudEventType_extractsCorrectly() {
        // "com.trustauth.mfa.triggered" → "MFA_TRIGGERED"
        AuthEvent event = buildEvent("com.trustauth.mfa.triggered", CORRELATION_ID);
        when(auditEventRepository.existsByCorrelationId(CORRELATION_ID)).thenReturn(false);

        auditConsumer.consume(event);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditEventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventType()).isEqualTo("MFA_TRIGGERED");
    }

    // ─── TEST 5: Missing userId in data → userId stored as null ──────────────

    @Test
    void consume_missingUserId_persistsWithNullUserId() {
        // Arrange — event data has no userId key
        AuthEvent event = new AuthEvent(
            "1.0", "com.trustauth.rate.limit.violated", "/test",
            UUID.randomUUID().toString(), OffsetDateTime.now(),
            CORRELATION_ID, TENANT_ID,
            Map.of("ipAddress", "10.0.0.1")   // no userId
        );
        when(auditEventRepository.existsByCorrelationId(CORRELATION_ID)).thenReturn(false);

        auditConsumer.consume(event);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditEventRepository).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isNull();
    }

    // ─── TEST 6: Null tenantId → falls back to "system" ──────────────────────

    @Test
    void consume_nullTenantId_usesFallback() {
        AuthEvent event = new AuthEvent(
            "1.0", "com.trustauth.login.success", "/test",
            UUID.randomUUID().toString(), OffsetDateTime.now(),
            CORRELATION_ID, null,  // null tenantId
            Map.of("userId", USER_ID.toString())
        );
        when(auditEventRepository.existsByCorrelationId(CORRELATION_ID)).thenReturn(false);

        auditConsumer.consume(event);

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditEventRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo("system");
    }

    // ─── TEST 7: Exception during processing → does NOT propagate (swallowed) ─
    // Injects a breaking ObjectMapper subclass to simulate serialization failure.
    // This avoids any Mockito involvement with ObjectMapper (JDK 24 incompatible).

    @Test
    void consume_exceptionDuringProcessing_doesNotPropagate() {
        // Arrange — use a custom ObjectMapper that throws on writeValueAsString
        ObjectMapper failingMapper = new ObjectMapper() {
            @Override
            public String writeValueAsString(Object value) throws JsonProcessingException {
                throw new JsonProcessingException("Simulated JSON serialization error") {};
            }
        };
        AuditConsumer consumerWithBadMapper = new AuditConsumer(auditEventRepository, failingMapper);

        AuthEvent event = buildEvent("com.trustauth.login.success", CORRELATION_ID);
        when(auditEventRepository.existsByCorrelationId(CORRELATION_ID)).thenReturn(false);

        // Must not throw — consumer errors must never crash the listener thread
        consumerWithBadMapper.consume(event);

        verify(auditEventRepository, never()).save(any());
    }
}
