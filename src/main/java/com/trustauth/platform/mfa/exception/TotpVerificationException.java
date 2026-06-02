package com.trustauth.platform.mfa.exception;

import com.trustauth.platform.common.exception.ValidationException;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
public class TotpVerificationException extends ValidationException {
    public TotpVerificationException() {
        super("The provided TOTP code is invalid", "mfa/verification-failed");
    }
}
