package com.trustauth.platform.common.websocket;

import com.trustauth.platform.event.dto.AuthEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class EventBroadcaster {

    private final SimpMessagingTemplate messagingTemplate;

    /** Broadcasts all security events to the Admin UI live feed */
    public void broadcast(AuthEvent event) {
        try {
            messagingTemplate.convertAndSend("/topic/security-events", event);
        } catch (Exception e) {
            log.warn("Failed to broadcast event to WebSocket type={}", event.type());
        }
    }

    /** Broadcasts CRITICAL events to a separate channel for alert popups */
    public void broadcastCritical(AuthEvent event) {
        try {
            messagingTemplate.convertAndSend("/topic/critical-alerts", event);
        } catch (Exception e) {
            log.warn("Failed to broadcast critical alert type={}", event.type());
        }
    }
}
