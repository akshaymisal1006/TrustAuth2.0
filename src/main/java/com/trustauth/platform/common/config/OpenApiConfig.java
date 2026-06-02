package com.trustauth.platform.common.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

// TrustAuth | Module: common.config | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_16_API_DEV_EXP.md
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "TrustAuth Platform API",
                version = "2.0",
                description = "Adaptive authentication platform with FIDO2, risk scoring, and TOTP MFA"
        )
)
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT"
)
public class OpenApiConfig {
}
