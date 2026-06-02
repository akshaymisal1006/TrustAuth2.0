package com.trustauth.platform.mfa.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
@Data
public class TotpVerifyRequest {
    @NotBlank(message = "mfaToken is required")
    private String mfaToken;

    @NotBlank
    @Size(min = 6, max = 6)
    @Pattern(regexp = "^[0-9]{6}$")
    private String code;
}
