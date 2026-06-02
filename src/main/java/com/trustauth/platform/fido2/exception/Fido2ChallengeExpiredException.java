package com.trustauth.platform.fido2.exception;

import com.trustauth.platform.common.exception.ValidationException;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
public class Fido2ChallengeExpiredException extends ValidationException {
    public Fido2ChallengeExpiredException() {
        super("FIDO2 challenge has expired or does not exist", "fido2/challenge-expired");
    }
}
