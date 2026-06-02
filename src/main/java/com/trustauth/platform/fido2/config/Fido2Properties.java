package com.trustauth.platform.fido2.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * @deprecated Phase 3: Use TenantRelyingPartyResolver for per-tenant RP config.
 * This class is kept for backward compatibility and fallback during migration.
 */
@Deprecated(since = "3.0")
@Configuration
@ConfigurationProperties(prefix = "trustauth.fido2")
@Getter
@Setter
public class Fido2Properties {
    private String rpId;
    private String rpName;
    private String origin;
    private int challengeTtlMinutes;
}
