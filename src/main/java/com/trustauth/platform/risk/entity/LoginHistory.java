package com.trustauth.platform.risk.entity;

import com.trustauth.platform.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// TrustAuth | Module: risk | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_25_RISK_P2_GEO_DETECTION.md
@Entity
@Table(name = "login_history", indexes = @Index(name = "idx_login_history_user_created", columnList = "user_id, created_at"))
@Getter
@Setter
@NoArgsConstructor
public class LoginHistory extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "device_fingerprint", length = 64)
    private String deviceFingerprint;

    @Column(name = "risk_score")
    private Integer riskScore;

    @Column(name = "risk_level", length = 10)
    private String riskLevel;

    @Column(nullable = false)
    private boolean success;

    // Phase 6 — GeoIP fields
    @Column(name = "country_code", length = 2)
    private String countryCode;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;
}
