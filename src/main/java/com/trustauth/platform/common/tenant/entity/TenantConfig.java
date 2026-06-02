package com.trustauth.platform.common.tenant.entity;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * Tenant configuration loaded from master database.
 * This is a POJO — NOT a JPA entity. Read via raw JdbcTemplate.
 *
 * Why not JPA: Spring Data JPA is bound to TenantDataSourceRouter.
 * Using JPA to read master DB creates a chicken-and-egg dependency cycle.
 */
@Getter
@Setter
@NoArgsConstructor
public class TenantConfig {
    private String tenantId;            // e.g. "acme-corp"
    private String dbUrl;               // e.g. "jdbc:postgresql://host:5432/tenant_acme"
    private String dbUsername;
    private String dbPassword;          // NEVER logged
    private String dbDriverClassName;   // "org.postgresql.Driver" (PostgreSQL only for MVP)
    private String dbDialect;           // "org.hibernate.dialect.PostgreSQLDialect"
    private TenantStatus status;        // PROVISIONING, ACTIVE, SUSPENDED, DEPROVISIONING
    private String rpId;                // FIDO2 Relying Party ID e.g. "acme.trustauth.io"
    private String rpName;              // FIDO2 RP display name e.g. "Acme Corp"
    private List<String> rpOrigins;     // Allowed origins e.g. ["https://acme.trustauth.io"]
    private int maxPoolSize;            // HikariCP pool size (default: 5)
    private Instant createdAt;
    private Instant updatedAt;

    /**
     * CRITICAL: Override toString() to mask password.
     * This prevents accidental credential exposure in logs.
     */
    @Override
    public String toString() {
        return "TenantConfig{tenantId='%s', dbUrl='%s', status=%s, rpId='%s'}"
            .formatted(tenantId, dbUrl, status, rpId);
    }
}
