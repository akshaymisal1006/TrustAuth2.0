package com.trustauth.platform.audit.config;

// TrustAuth | Module: audit | Spec: TECH_SPEC_35_AUDIT_P2_RETENTION.md
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "trustauth.audit")
@Getter
@Setter
public class AuditProperties {

    /** Events older than this many days are eligible for deletion. Default: 90 */
    private int retentionDays = 90;

    /** Number of rows deleted per batch transaction. Default: 1000 */
    private int cleanupBatchSize = 1000;
}
