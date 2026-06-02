package com.trustauth.platform.common.tenant.service;

import com.trustauth.platform.common.tenant.exception.UnsupportedDatabaseException;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;

@Slf4j
@Service
public class TenantMigrationService {

    /**
     * Runs Flyway migrations against a tenant database.
     * Uses vendor-specific migration path (e.g., "tenants/postgresql").
     *
     * @param dataSource the tenant's HikariDataSource
     * @param driverClassName used to resolve the vendor path
     */
    public void migrateTenant(DataSource dataSource, String driverClassName) {
        String vendorPath = resolveVendorPath(driverClassName);

        Flyway flyway = Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration/tenants/" + vendorPath)
            .baselineOnMigrate(true)
            .outOfOrder(true)
            .validateOnMigrate(false)
            .load();

        MigrateResult result = flyway.migrate();
        log.info("Tenant migration complete: {} migrations applied, target version: {}",
            result.migrationsExecuted, result.targetSchemaVersion);
    }

    /**
     * Resolves vendor-specific migration folder from JDBC driver.
     * Phase 3 MVP: PostgreSQL only.
     */
    private String resolveVendorPath(String driverClassName) {
        return switch (driverClassName) {
            case "org.postgresql.Driver" -> "postgresql";
            case "com.mysql.cj.jdbc.Driver" -> "mysql";       // Phase 4
            case "oracle.jdbc.OracleDriver" -> "oracle";       // Phase 4
            default -> throw new UnsupportedDatabaseException(driverClassName);
        };
    }
}
