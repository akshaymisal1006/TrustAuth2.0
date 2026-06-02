package com.trustauth.platform.fido2.exception;

import com.trustauth.platform.common.exception.ValidationException;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
public class Fido2VerificationException extends ValidationException {
    public Fido2VerificationException(String message) {
        super(message, "fido2/verification-failed");
    }

    public Fido2VerificationException(String message, Throwable cause) {
        super(message, "fido2/verification-failed");
        initCause(cause);
    }
}
