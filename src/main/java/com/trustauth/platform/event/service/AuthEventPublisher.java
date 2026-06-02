package com.trustauth.platform.event.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.trustauth.platform.event.dto.AuthEvent;
import com.trustauth.platform.event.entity.OutboxEvent;
import com.trustauth.platform.event.repository.OutboxEventRepository;
import com.trustauth.platform.event.entity.AuthEventType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// TrustAuth | Module: event | Day: 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_09_EVENT.md
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthEventPublisher {

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    // We no longer use @Async here. We want this to participate in the
    // existing database transaction (e.g. the login transaction).
    // If the transaction rolls back, the outbox event rolls back too.
    public void publish(AuthEventType type, AuthEvent event, String userId) {
        try {
            String partitionKey = event.tenantId() != null ? event.tenantId() : userId;
            String payload = objectMapper.writeValueAsString(event);
            
            OutboxEvent outboxEvent = new OutboxEvent();
            outboxEvent.setTopic(type.topic());
            outboxEvent.setPartitionKey(partitionKey);
            outboxEvent.setPayload(payload);
            
            outboxEventRepository.save(outboxEvent);
            log.debug("Saved outbox event for topic={} partitionKey={}", type.topic(), partitionKey);
        } catch (Exception e) {
            log.warn("Failed to save outbox event {} correlationId={}",
                    event.type(), event.correlationId(), e);
        }
    }

    public void publishLoginSuccess(UUID userId, int riskScore,
                                     String riskLevel, String ipAddress) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.LOGIN_SUCCESS,
                "/api/v1/fido2/login/verify",
                Map.of(
                        "userId", userId.toString(),
                        "riskScore", riskScore,
                        "riskLevel", riskLevel,
                        "policyDecision", "ALLOW",
                        "ipAddress", ipAddress
                )
        );
        publish(AuthEventType.LOGIN_SUCCESS, event, userId.toString());
    }

    public void publishLoginFailure(UUID userId, String reason, String ipAddress) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.LOGIN_FAILURE,
                "/api/v1/fido2/login/verify",
                Map.of(
                        "userId", userId.toString(),
                        "reason", reason,
                        "ipAddress", ipAddress
                )
        );
        publish(AuthEventType.LOGIN_FAILURE, event, userId.toString());
    }

    public void publishMfaTriggered(UUID userId, int riskScore, String riskLevel) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.MFA_TRIGGERED,
                "/api/v1/fido2/login/verify",
                Map.of(
                        "userId", userId.toString(),
                        "riskScore", riskScore,
                        "riskLevel", riskLevel
                )
        );
        publish(AuthEventType.MFA_TRIGGERED, event, userId.toString());
    }

    public void publishMfaSuccess(UUID userId) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.MFA_SUCCESS,
                "/api/v1/mfa/totp/verify",
                Map.of(
                        "userId", userId.toString()
                )
        );
        publish(AuthEventType.MFA_SUCCESS, event, userId.toString());
    }

    public void publishMfaFailure(UUID userId, int attempts) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.MFA_FAILURE,
                "/api/v1/mfa/totp/verify",
                Map.of(
                        "userId", userId.toString(),
                        "attempts", attempts
                )
        );
        publish(AuthEventType.MFA_FAILURE, event, userId.toString());
    }

    public void publishPolicyBlock(UUID userId, int riskScore,
                                   String riskLevel, List<String> factors) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.POLICY_BLOCK,
                "/api/v1/fido2/login/verify",
                Map.of(
                        "userId", userId.toString(),
                        "riskScore", riskScore,
                        "riskLevel", riskLevel,
                        "factors", factors
                )
        );
        publish(AuthEventType.POLICY_BLOCK, event, userId.toString());
    }

    public void publishRateLimitViolated(String ipAddress, String tenantId, String path) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.RATE_LIMIT_VIOLATED,
                path,
                Map.of(
                        "ipAddress", ipAddress,
                        "tenantId", tenantId != null ? tenantId : "default"
                )
        );
        publish(AuthEventType.RATE_LIMIT_VIOLATED, event, ipAddress);
    }

    public void publishTokenRevoked(String userId, String reason) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.TOKEN_REVOKED,
                "/api/v1/auth/logout",
                Map.of(
                        "userId", userId,
                        "reason", reason
                )
        );
        publish(AuthEventType.TOKEN_REVOKED, event, userId);
    }

    public void publishTokenRefreshed(String userId) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.TOKEN_REFRESHED,
                "/api/v1/auth/refresh",
                Map.of(
                        "userId", userId
                )
        );
        publish(AuthEventType.TOKEN_REFRESHED, event, userId);
    }

    public void publishFido2CredentialRegistered(String userId, String credentialId) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.FIDO2_CREDENTIAL_REGISTERED,
                "/api/v1/fido2/register/verify",
                Map.of(
                        "userId", userId,
                        "credentialId", credentialId
                )
        );
        publish(AuthEventType.FIDO2_CREDENTIAL_REGISTERED, event, userId);
    }

    public void publishFido2CredentialDeleted(String userId, String credentialId) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.FIDO2_CREDENTIAL_DELETED,
                "/api/v1/fido2/credentials",
                Map.of(
                        "userId", userId,
                        "credentialId", credentialId
                )
        );
        publish(AuthEventType.FIDO2_CREDENTIAL_DELETED, event, userId);
    }

    public void publishTotpEnrolled(String userId) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.TOTP_ENROLLED,
                "/api/v1/mfa/totp/verify-setup",
                Map.of(
                        "userId", userId
                )
        );
        publish(AuthEventType.TOTP_ENROLLED, event, userId);
    }

    public void publishTotpUnenrolled(String userId) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.TOTP_UNENROLLED,
                "/api/v1/mfa/totp",
                Map.of(
                        "userId", userId
                )
        );
        publish(AuthEventType.TOTP_UNENROLLED, event, userId);
    }

    public void publishAccountLocked(String userId, int failedAttempts, String ipAddress) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.ACCOUNT_LOCKED,
                "/api/v1/fido2/login/verify",
                Map.of(
                        "userId", userId,
                        "failedAttempts", failedAttempts,
                        "ipAddress", ipAddress
                )
        );
        publish(AuthEventType.ACCOUNT_LOCKED, event, userId);
    }

    public void publishAccountUnlocked(String userId, String adminUsername) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.ACCOUNT_UNLOCKED,
                "/api/v1/users/" + userId + "/unlock",
                Map.of(
                        "userId", userId,
                        "adminUsername", adminUsername
                )
        );
        publish(AuthEventType.ACCOUNT_UNLOCKED, event, userId);
    }

    public void publishTenantProvisioned(String tenantId) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.TENANT_PROVISIONED,
                "/api/v1/tenants",
                Map.of(
                        "tenantId", tenantId
                )
        );
        publish(AuthEventType.TENANT_PROVISIONED, event, tenantId);
    }

    public void publishTenantSuspended(String tenantId) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.TENANT_SUSPENDED,
                "/api/v1/tenants/" + tenantId + "/suspend",
                Map.of(
                        "tenantId", tenantId
                )
        );
        publish(AuthEventType.TENANT_SUSPENDED, event, tenantId);
    }

    public void publishTenantDeleted(String tenantId) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.TENANT_DELETED,
                "/api/v1/tenants/" + tenantId,
                Map.of(
                        "tenantId", tenantId
                )
        );
        publish(AuthEventType.TENANT_DELETED, event, tenantId);
    }

    public void publishSuspiciousIpDetected(String ipAddress, String tenantId, String reason) {
        AuthEvent event = AuthEvent.of(
                AuthEventType.SUSPICIOUS_IP_DETECTED,
                "/api/v1/fido2/login/verify",
                Map.of(
                        "ipAddress", ipAddress,
                        "tenantId", tenantId != null ? tenantId : "default",
                        "reason", reason
                )
        );
        publish(AuthEventType.SUSPICIOUS_IP_DETECTED, event, ipAddress);
    }
}
