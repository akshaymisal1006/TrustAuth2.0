package com.trustauth.platform.mfa.exception;

import com.trustauth.platform.common.exception.ValidationException;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
public class TotpChallengeExpiredException extends ValidationException {
    public TotpChallengeExpiredException() {
        super("The MFA challenge has expired. Please restart the login flow.", "mfa/challenge-expired");
    }
}
