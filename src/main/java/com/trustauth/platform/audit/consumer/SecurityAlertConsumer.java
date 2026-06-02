package com.trustauth.platform.audit.consumer;

import com.trustauth.platform.common.websocket.EventBroadcaster;
import com.trustauth.platform.event.dto.AuthEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
@Slf4j
@RequiredArgsConstructor
public class SecurityAlertConsumer {

    private final EventBroadcaster eventBroadcaster;

    private static final Set<String> HIGH_SEVERITY_TYPES = Set.of(
        "com.trustauth.account.locked",
        "com.trustauth.policy.block",
        "com.trustauth.rate.limit.violated",
        "com.trustauth.suspicious.ip.detected"
    );

    @KafkaListener(
        topics = "security.alerts",
        groupId = "security-alert-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onAlert(AuthEvent event) {
        try {
            log.info("Security alert received type={} tenantId={}",
                    event.type(), event.tenantId());

            // Push to Admin UI via WebSocket
            eventBroadcaster.broadcast(event);

            // If critical severity -> also fire configured webhook
            if (HIGH_SEVERITY_TYPES.contains(event.type())) {
                eventBroadcaster.broadcastCritical(event);
            }

        } catch (Exception e) {
            log.error("Failed to process security alert correlationId={}",
                    event.correlationId(), e);
        }
    }
}
