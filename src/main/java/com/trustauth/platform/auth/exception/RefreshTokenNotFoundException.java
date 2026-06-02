package com.trustauth.platform.auth.exception;

import com.trustauth.platform.common.exception.AuthenticationException;

// TrustAuth | Module: auth | Day: 5
// Tool: Kimi K2.6 | Spec: TECH_SPEC_07_AUTH.md
public class RefreshTokenNotFoundException extends AuthenticationException {

    public RefreshTokenNotFoundException(String message, String typeSlug) {
        super(message, typeSlug);
    }
}
