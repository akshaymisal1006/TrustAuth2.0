package com.trustauth.platform.fido2.entity;

import com.trustauth.platform.common.entity.BaseEntity;
import com.trustauth.platform.user.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Entity
@Table(name = "fido2_credentials")
@Getter
@Setter
public class Fido2Credential extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "credential_id", nullable = false, unique = true)
    private byte[] credentialId;        // Raw bytes from WebAuthn response

    @Column(name = "public_key", nullable = false, columnDefinition = "TEXT")
    private String publicKey;           // Base64 encoded COSE public key

    @Column(name = "sign_count", nullable = false)
    private long signCount;             // Monotonically increasing counter

    @Column(name = "aaguid", length = 36)
    private String aaguid;             // Authenticator attestation GUID

    @Column(name = "is_revoked", nullable = false)
    private boolean isRevoked;          // default: false

    @Column(name = "device_name", length = 100)
    private String deviceName;

    @Column(name = "transports", length = 100)
    private String transports;

    @Column(name = "is_passkey", nullable = false)
    private boolean isPasskey = false;

    @Column(name = "last_used_at")
    private java.time.OffsetDateTime lastUsedAt;
}
