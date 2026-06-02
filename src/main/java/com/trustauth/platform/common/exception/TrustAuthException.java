package com.trustauth.platform.common.exception;

import lombok.Getter;

// TrustAuth | Module: common | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_01_COMMON.md
@Getter
public abstract class TrustAuthException extends RuntimeException {

    private final int httpStatus;
    private final String typeSlug;

    protected TrustAuthException(String message, int httpStatus, String typeSlug) {
        super(message);
        this.httpStatus = httpStatus;
        this.typeSlug = typeSlug;
    }

    public String getTypeUrl() {
        return "https://trustauth.dev/errors/" + typeSlug;
    }
}
