package com.trustauth.platform.fido2.exception;

import com.trustauth.platform.common.exception.AuthorizationException;

// TrustAuth | Module: fido2 | Day: 2-3
// Tool: Kimi K2.6 | Spec: TECH_SPEC_04_FIDO2.md + OPUS_SPECS.md Day 2-3
public class AccountLockedException extends AuthorizationException {
    public AccountLockedException() {
        super("User account is locked", "user/account-locked");
    }
}
