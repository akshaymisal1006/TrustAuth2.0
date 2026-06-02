package com.trustauth.platform.mfa.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
@Data
public class TotpVerifySetupRequest {
    @NotBlank
    @Size(min = 6, max = 6, message = "TOTP code must be exactly 6 digits")
    @Pattern(regexp = "^[0-9]{6}$", message = "TOTP code must contain only digits")
    private String code;
}
