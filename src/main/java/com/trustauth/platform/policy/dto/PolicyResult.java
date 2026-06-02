package com.trustauth.platform.policy.dto;

import com.trustauth.platform.policy.entity.PolicyDecision;

import java.util.List;

// TrustAuth | Module: policy | Day: 4
// Tool: Kimi K2.6 | Spec: TECH_SPEC_06_POLICY.md
public record PolicyResult(
    PolicyDecision decision,
    String riskLevel,
    List<String> factors
) {
    public PolicyResult {
        factors = List.copyOf(factors);
    }
}
