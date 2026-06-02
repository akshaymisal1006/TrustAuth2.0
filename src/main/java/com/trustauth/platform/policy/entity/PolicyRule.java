package com.trustauth.platform.policy.entity;

import com.trustauth.platform.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// TrustAuth | Module: policy | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_28 + TECH_SPEC_29
@Entity
@Table(name = "policy_rules")
@Getter
@Setter
@NoArgsConstructor
public class PolicyRule extends BaseEntity {

    @Column(nullable = false, length = 50)
    private String operation;

    @Column(name = "risk_level", nullable = false, length = 10)
    private String riskLevel;

    @Column(nullable = false, length = 10)
    private String decision;

    @Column(nullable = false)
    private int priority;

    @Column(nullable = false)
    private boolean enabled = true;

    // SPEC_28 — Tenant-scoped rules
    @Column(name = "tenant_id", length = 64)
    private String tenantId;

    // SPEC_29 — Factor-based override pattern
    @Column(name = "factor_pattern", length = 200)
    private String factorPattern;
}
