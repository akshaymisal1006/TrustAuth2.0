package com.trustauth.platform.fido2.dto;

import lombok.Data;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Data
public class LoginOptionsRequest {
    private String username;
}
