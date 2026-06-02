package com.trustauth.platform.common.exception;

// TrustAuth | Module: common | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_01_COMMON.md
public class PreconditionFailedException extends TrustAuthException {

    public PreconditionFailedException(String message, String typeSlug) {
        super(message, 412, typeSlug);
    }
}
