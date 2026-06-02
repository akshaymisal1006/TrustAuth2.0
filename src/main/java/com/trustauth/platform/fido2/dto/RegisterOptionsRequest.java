package com.trustauth.platform.fido2.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Data
public class RegisterOptionsRequest {
    @NotBlank(message = "Username is required")
    private String username;

    @JsonProperty("mode")
    private String mode;

    @JsonProperty("deviceName")
    private String deviceName;
}
