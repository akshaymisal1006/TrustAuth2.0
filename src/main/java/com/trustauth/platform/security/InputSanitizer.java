package com.trustauth.platform.security;

import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.text.Normalizer;

// TrustAuth | Module: security | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_13_SECURITY_HARDENING.md
@Component
public class InputSanitizer {

    public String sanitize(String input) {
        if (input == null) {
            return null;
        }
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFKC);
        String trimmed = normalized.trim();
        return HtmlUtils.htmlEscape(trimmed);
    }
}
