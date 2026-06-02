package com.trustauth.platform.common.exception;

// TrustAuth | Module: common | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_01_COMMON.md
public class AuthenticationException extends TrustAuthException {

    public AuthenticationException(String message, String typeSlug) {
        super(message, 401, typeSlug);
    }
}
