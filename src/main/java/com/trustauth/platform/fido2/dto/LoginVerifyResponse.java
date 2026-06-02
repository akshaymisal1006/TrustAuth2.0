package com.trustauth.platform.fido2.dto;

import lombok.Builder;
import lombok.Data;

import java.util.UUID;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Data
@Builder
public class LoginVerifyResponse {
    private String action; // "ALLOW" or "STEP_UP"
    private String accessToken;
    private String refreshToken;
    private Integer expiresIn;
    private String tokenType;
    private UUID userId;
    private String riskLevel;
    private String mfaToken;
    private String message;
}
