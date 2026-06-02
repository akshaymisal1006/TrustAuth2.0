package com.trustauth.platform.fido2.dto;

import lombok.Builder;
import lombok.Data;

import java.util.UUID;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Data
@Builder
public class RegisterVerifyResponse {
    private UUID userId;
    private String credentialId;
    private String message;
}
