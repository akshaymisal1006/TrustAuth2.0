package com.trustauth.platform.audit.consumer;

import com.trustauth.platform.common.websocket.EventBroadcaster;
import com.trustauth.platform.event.dto.AuthEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// TrustAuth | Module: audit | Spec: TECH_SPEC_30_AUDIT_P0_TESTS.md
// NOTE: EventBroadcaster is a concrete @Service — JDK 24 inline mocks cannot subclass it.
// We use a hand-rolled spy (tracking anonymous subclass) to record broadcast calls
// without any Mockito involvement with the concrete class.
class SecurityAlertConsumerTest {

    // ── Hand-rolled spy: records which methods were called and with what args ──
    private static class SpyEventBroadcaster extends EventBroadcaster {
        final List<AuthEvent> broadcastCalls = new ArrayList<>();
        final List<AuthEvent> broadcastCriticalCalls = new ArrayList<>();
        boolean broadcastShouldThrow = false;

        // null is safe — both methods are overridden, super is never invoked
        SpyEventBroadcaster() {
            super(null);
        }

        @Override
        public void broadcast(AuthEvent event) {
            if (broadcastShouldThrow) throw new RuntimeException("WS error");
            broadcastCalls.add(event);
        }

        @Override
        public void broadcastCritical(AuthEvent event) {
            broadcastCriticalCalls.add(event);
        }
    }

    private SpyEventBroadcaster spyBroadcaster;
    private SecurityAlertConsumer securityAlertConsumer;

    @BeforeEach
    void setUp() {
        spyBroadcaster = new SpyEventBroadcaster();
        securityAlertConsumer = new SecurityAlertConsumer(spyBroadcaster);
    }

    private AuthEvent buildEvent(String type) {
        return new AuthEvent(
            "1.0", type, "/test",
            UUID.randomUUID().toString(), OffsetDateTime.now(),
            UUID.randomUUID().toString(), "client_alpha",
            Map.of()
        );
    }

    // ─── TEST 1: All events broadcast to standard channel ────────────────────

    @Test
    void onAlert_anyEvent_broadcastsToStandardChannel() {
        AuthEvent event = buildEvent("com.trustauth.login.success");
        securityAlertConsumer.onAlert(event);
        assertThat(spyBroadcaster.broadcastCalls).hasSize(1);
        assertThat(spyBroadcaster.broadcastCalls.get(0)).isSameAs(event);
    }

    // ─── TEST 2: HIGH_SEVERITY events also trigger critical channel ──────────

    @ParameterizedTest
    @ValueSource(strings = {
        "com.trustauth.account.locked",
        "com.trustauth.policy.block",
        "com.trustauth.rate.limit.violated",
        "com.trustauth.suspicious.ip.detected"
    })
    void onAlert_highSeverityEvent_alsoBroadcastsCritical(String eventType) {
        // Fresh spy per parameterized run
        SpyEventBroadcaster spy = new SpyEventBroadcaster();
        SecurityAlertConsumer consumer = new SecurityAlertConsumer(spy);

        AuthEvent event = buildEvent(eventType);
        consumer.onAlert(event);

        assertThat(spy.broadcastCalls).hasSize(1);
        assertThat(spy.broadcastCriticalCalls).hasSize(1);
        assertThat(spy.broadcastCriticalCalls.get(0)).isSameAs(event);
    }

    // ─── TEST 3: Non-critical events do NOT trigger critical channel ──────────

    @Test
    void onAlert_normalEvent_doesNotBroadcastCritical() {
        AuthEvent event = buildEvent("com.trustauth.mfa.success");
        securityAlertConsumer.onAlert(event);

        assertThat(spyBroadcaster.broadcastCalls).hasSize(1);
        assertThat(spyBroadcaster.broadcastCriticalCalls).isEmpty();
    }

    // ─── TEST 4: Exception in broadcaster → does NOT propagate ───────────────

    @Test
    void onAlert_broadcasterThrows_doesNotPropagate() {
        spyBroadcaster.broadcastShouldThrow = true;
        AuthEvent event = buildEvent("com.trustauth.account.locked");

        // Must not throw — Kafka consumer threads must never crash
        securityAlertConsumer.onAlert(event);
    }
}
