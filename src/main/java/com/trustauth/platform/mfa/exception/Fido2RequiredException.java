package com.trustauth.platform.mfa.exception;

import com.trustauth.platform.common.exception.PreconditionFailedException;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
public class Fido2RequiredException extends PreconditionFailedException {
    public Fido2RequiredException() {
        super("FIDO2 credential is required before enabling TOTP", "mfa/fido2-required");
    }
}
