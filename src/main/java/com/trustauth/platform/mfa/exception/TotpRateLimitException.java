package com.trustauth.platform.mfa.exception;

import com.trustauth.platform.common.exception.RateLimitException;

// TrustAuth | Module: mfa | Day: 7
// Tool: Kimi K2.6 | Spec: TECH_SPEC_08_MFA.md + OPUS_SPECS.md Day 7
public class TotpRateLimitException extends RateLimitException {
    public TotpRateLimitException() {
        super("Maximum TOTP attempts exceeded. Please restart the login flow.", "mfa/rate-limit-exceeded");
    }
}
