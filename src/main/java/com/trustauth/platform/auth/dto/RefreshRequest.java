package com.trustauth.platform.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// TrustAuth | Module: auth | Day: 5
// Tool: Kimi K2.6 | Spec: TECH_SPEC_07_AUTH.md
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RefreshRequest {

    @NotBlank(message = "refreshToken is required")
    private String refreshToken;
}
