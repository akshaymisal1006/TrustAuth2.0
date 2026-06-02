package com.trustauth.platform.mfa.dto;

import lombok.Builder;
import lombok.Data;

import java.time.OffsetDateTime;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
@Data
@Builder
public class TotpStatusResponse {
    private boolean enabled;
    private OffsetDateTime verifiedAt;
}
