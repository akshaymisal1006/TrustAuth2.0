package com.trustauth.platform.common.config;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.CommonsRequestLoggingFilter;

// TrustAuth | Module: common.config | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_16_API_DEV_EXP.md
@Component
@ConditionalOnProperty(name = "trustauth.debug.request-logging", havingValue = "true")
@Slf4j
public class RequestLoggingFilter extends CommonsRequestLoggingFilter {

    public RequestLoggingFilter() {
        setIncludeQueryString(true);
        setIncludePayload(false);
        setMaxPayloadLength(10000);
        setIncludeHeaders(true);
        setHeaderPredicate(header -> !header.equalsIgnoreCase("Authorization"));
        setAfterMessagePrefix("REQUEST DATA: ");
    }

    @Override
    protected boolean shouldLog(HttpServletRequest request) {
        return log.isDebugEnabled();
    }
}
