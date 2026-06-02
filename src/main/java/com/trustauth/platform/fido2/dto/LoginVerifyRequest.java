package com.trustauth.platform.fido2.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Data
public class LoginVerifyRequest {
    @NotBlank(message = "Challenge ID is required")
    private String challengeId;

    @NotBlank(message = "Credential ID is required")
    private String id;

    @NotBlank(message = "Raw credential ID is required")
    private String rawId;

    @NotNull(message = "Response is required")
    private Response response;

    @NotBlank(message = "Type is required")
    private String type;

    @Data
    public static class Response {
        @NotBlank(message = "ClientDataJSON is required")
        private String clientDataJSON;

        @NotBlank(message = "AuthenticatorData is required")
        private String authenticatorData;

        @NotBlank(message = "Signature is required")
        private String signature;

        private String userHandle;
    }
}
