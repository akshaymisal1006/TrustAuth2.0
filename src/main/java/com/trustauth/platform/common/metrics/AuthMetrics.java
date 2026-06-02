package com.trustauth.platform.common.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

// TrustAuth | Module: common.metrics | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_11_OBSERVABILITY.md
@Component
@RequiredArgsConstructor
public class AuthMetrics {

    public static final String LOGIN_DURATION = "trustauth.login.duration";
    public static final String LOGIN_TOTAL = "trustauth.login.total";
    public static final String RISK_SCORE = "trustauth.risk.score";
    public static final String MFA_TOTAL = "trustauth.mfa.total";
    public static final String REGISTER_TOTAL = "trustauth.register.total";
    public static final String POLICY_DECISION_TOTAL = "trustauth.policy.decision.total";

    private final MeterRegistry meterRegistry;
    private final AtomicInteger currentRiskScore = new AtomicInteger(0);

    @PostConstruct
    public void init() {
        Gauge.builder(RISK_SCORE, currentRiskScore, AtomicInteger::get)
                .register(meterRegistry);
    }

    public void recordLoginDuration(String outcome, long millis) {
        Timer.builder(LOGIN_DURATION)
                .tag("outcome", outcome)
                .register(meterRegistry)
                .record(millis, TimeUnit.MILLISECONDS);
    }

    public void incrementLogin(String outcome) {
        Counter.builder(LOGIN_TOTAL)
                .tag("outcome", outcome)
                .register(meterRegistry)
                .increment();
    }

    public void recordRiskScore(int score) {
        currentRiskScore.set(score);
    }

    public void incrementMfa(String outcome) {
        Counter.builder(MFA_TOTAL)
                .tag("outcome", outcome)
                .register(meterRegistry)
                .increment();
    }

    public void incrementRegister(String outcome) {
        Counter.builder(REGISTER_TOTAL)
                .tag("outcome", outcome)
                .register(meterRegistry)
                .increment();
    }

    public void incrementPolicyDecision(String decision) {
        Counter.builder(POLICY_DECISION_TOTAL)
                .tag("decision", decision)
                .register(meterRegistry)
                .increment();
    }
}
