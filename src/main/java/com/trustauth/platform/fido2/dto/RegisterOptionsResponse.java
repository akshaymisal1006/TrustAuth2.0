package com.trustauth.platform.fido2.dto;

import lombok.Builder;
import lombok.Data;

import java.util.Map;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Data
@Builder
public class RegisterOptionsResponse {
    private String challengeId;
    private String rpId;
    private String rpName;
    private String userId;
    private String username;
    private String challenge;
    private int timeout;
    private String attestation;
    private Map<String, Object> authenticatorSelection;
    private Map<String, Object> extensions;
}
