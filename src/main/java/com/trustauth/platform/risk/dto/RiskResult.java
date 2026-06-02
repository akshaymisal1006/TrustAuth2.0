package com.trustauth.platform.risk.dto;

import com.trustauth.platform.risk.entity.RiskLevel;

import java.util.List;

// TrustAuth | Module: risk | Day: 4
// Tool: Kimi K2.6 | Spec: TECH_SPEC_05_RISK.md
public record RiskResult(
    int score,
    RiskLevel level,
    List<String> factors
) {
    public RiskResult {
        if (score < 0 || score > 100)
            throw new IllegalArgumentException("Risk score must be between 0 and 100");
        factors = List.copyOf(factors);
    }
}
