package com.trustauth.platform.mfa.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
@Configuration
@ConfigurationProperties(prefix = "trustauth.totp")
@Getter
@Setter
public class TotpProperties {
    private String encryptionKey;   // Base64 encoded 256-bit AES key
    private int windowSize = 1;         // default: 1 (±1 time step tolerance)
    private int maxAttempts = 5;        // default: 5
    private int attemptTtlMinutes = 10;  // default: 10
    private int challengeTtlMinutes = 3; // default: 3
}
