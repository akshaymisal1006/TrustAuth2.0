package com.trustauth.platform.mfa.entity;

import com.trustauth.platform.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
@Entity
@Table(name = "totp_secrets")
@Getter
@Setter
public class TotpSecret extends BaseEntity {

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(name = "encrypted_secret", nullable = false, columnDefinition = "TEXT")
    private String encryptedSecret;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "verified_at")
    private OffsetDateTime verifiedAt;
}
