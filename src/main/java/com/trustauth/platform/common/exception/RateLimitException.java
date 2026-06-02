package com.trustauth.platform.common.exception;

// TrustAuth | Module: common | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_01_COMMON.md
public class RateLimitException extends TrustAuthException {

    public RateLimitException(String message, String typeSlug) {
        super(message, 429, typeSlug);
    }
}
