package com.trustauth.platform.auth.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

// TrustAuth | Module: auth | Day: 5
// Tool: Kimi K2.6 | Spec: TECH_SPEC_07_AUTH.md
@Configuration
@Getter
@Setter
@ConfigurationProperties(prefix = "trustauth.jwt")
public class JwtProperties {

    private String issuer = "trustauth";
    private int accessTokenTtlMinutes = 15;
    private String privateKeyPath = "classpath:keys/private.pem";
    private String publicKeyPath = "classpath:keys/public.pem";
}
