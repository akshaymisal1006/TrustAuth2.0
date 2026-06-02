package com.trustauth.platform.event.entity;

// TrustAuth | Module: event | Day: 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_09_EVENT.md
public enum AuthEventType {

    LOGIN_SUCCESS,
    LOGIN_FAILURE,
    MFA_TRIGGERED,
    MFA_SUCCESS,
    MFA_FAILURE,
    POLICY_BLOCK,
    RATE_LIMIT_VIOLATED,
    TOKEN_REVOKED,
    TOKEN_REFRESHED,
    FIDO2_CREDENTIAL_REGISTERED,
    FIDO2_CREDENTIAL_DELETED,
    TOTP_ENROLLED,
    TOTP_UNENROLLED,
    ACCOUNT_LOCKED,
    ACCOUNT_UNLOCKED,
    TENANT_PROVISIONED,
    TENANT_SUSPENDED,
    TENANT_DELETED,
    SUSPICIOUS_IP_DETECTED;

    public String toCloudEventType() {
        return "com.trustauth." + name().toLowerCase().replace('_', '.');
    }

    public String topic() {
        return switch (this) {
            case TENANT_PROVISIONED, TENANT_SUSPENDED, TENANT_DELETED
                    -> "tenant.lifecycle";
            case FIDO2_CREDENTIAL_REGISTERED, FIDO2_CREDENTIAL_DELETED,
                 TOTP_ENROLLED, TOTP_UNENROLLED
                    -> "credential.events";
            case ACCOUNT_LOCKED, ACCOUNT_UNLOCKED, RATE_LIMIT_VIOLATED,
                 SUSPICIOUS_IP_DETECTED, POLICY_BLOCK
                    -> "security.alerts";
            default -> "auth.events";
        };
    }
}
