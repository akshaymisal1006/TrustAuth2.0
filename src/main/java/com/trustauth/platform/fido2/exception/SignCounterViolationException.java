package com.trustauth.platform.fido2.exception;

import com.trustauth.platform.common.exception.ValidationException;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
public class SignCounterViolationException extends ValidationException {
    public SignCounterViolationException(String message) {
        super(message, "fido2/sign-counter-violation");
    }
}
