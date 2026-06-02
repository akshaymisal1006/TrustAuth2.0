package com.trustauth.platform.risk.entity;

// TrustAuth | Module: risk | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_24_RISK_P1_CRITICAL_LEVEL.md
public enum RiskLevel {
    LOW,      // score 0–25
    MEDIUM,   // score 26–50
    HIGH,     // score 51–80
    CRITICAL; // score 81–100

    public static RiskLevel fromScore(int score) {
        if (score <= 25) return LOW;
        if (score <= 50) return MEDIUM;
        if (score <= 80) return HIGH;
        return CRITICAL;
    }
}
