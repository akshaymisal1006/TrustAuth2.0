package com.trustauth.platform.fido2.config;

import com.webauthn4j.WebAuthnManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
@Configuration
public class WebAuthnConfig {

    @Bean
    public WebAuthnManager webAuthnManager() {
        // NONE attestation — we do not verify authenticator certificates
        // This is correct for consumer passwordless (not enterprise PKI)
        return WebAuthnManager.createNonStrictWebAuthnManager();
    }
}
