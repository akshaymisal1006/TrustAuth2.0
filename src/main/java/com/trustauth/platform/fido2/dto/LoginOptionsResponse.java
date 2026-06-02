package com.trustauth.platform.fido2.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Data
@Builder
public class LoginOptionsResponse {
    private String challengeId;
    private String challenge;
    private String rpId;
    private int timeout;
    private String userVerification;
    private List<Map<String, Object>> allowCredentials;
}
