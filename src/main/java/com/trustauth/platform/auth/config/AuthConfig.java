package com.trustauth.platform.auth.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

// TrustAuth | Module: auth | Day: 5
// Tool: Kimi K2.6 | Spec: TECH_SPEC_07_AUTH.md
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class AuthConfig {
}
