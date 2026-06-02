package com.trustauth.platform.user.exception;

import com.trustauth.platform.common.exception.ConflictException;

// TrustAuth | Module: user | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_02_USER.md
public class UserAlreadyExistsException extends ConflictException {

    public UserAlreadyExistsException(String message, String typeSlug) {
        super(message, typeSlug);
    }
}
