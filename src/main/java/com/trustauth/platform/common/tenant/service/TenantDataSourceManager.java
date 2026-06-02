package com.trustauth.platform.common.tenant.service;

import com.trustauth.platform.common.tenant.config.TenantDataSourceRouter;
import com.trustauth.platform.common.tenant.config.TenantDialectRegistry;
import com.trustauth.platform.common.tenant.entity.TenantConfig;
import com.trustauth.platform.common.tenant.entity.TenantStatus;
import com.trustauth.platform.common.tenant.exception.TenantAlreadyExistsException;
import com.trustauth.platform.common.tenant.exception.TenantNotFoundException;
import com.trustauth.platform.common.tenant.repository.MasterConfigRepository;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class TenantDataSourceManager {

    private final MasterConfigRepository masterConfigRepo;
    private final TenantDataSourceRouter router;
    private final TenantMigrationService migrationService;
    private final TenantDialectRegistry dialectRegistry;
    private final ConcurrentHashMap<String, HikariDataSource> activePools = new ConcurrentHashMap<>();

    @PostConstruct
    public void initTenants() {
        List<TenantConfig> tenants = masterConfigRepo.findAllActiveTenants();

        Map<Object, Object> dataSources = new HashMap<>();
        for (TenantConfig config : tenants) {
            try {
                HikariDataSource ds = buildDataSource(config);
                migrationService.migrateTenant(ds, config.getDbDriverClassName());
                dataSources.put(config.getTenantId(), ds);
                activePools.put(config.getTenantId(), ds);
                dialectRegistry.register(config.getTenantId(), config.getDbDriverClassName());
                log.info("Initialized tenant datasource: {}", config.getTenantId());
            } catch (Exception e) {
                log.error("Failed to initialize tenant: {}", config.getTenantId(), e);
                // Don't fail startup for one broken tenant
            }
        }

        router.setTargetDataSources(dataSources);
        if (!dataSources.isEmpty()) {
            // Set first active tenant as default (for Hibernate schema validation)
            router.setDefaultTargetDataSource(dataSources.values().iterator().next());
        }
        router.afterPropertiesSet();

        log.info("Initialized {} tenant datasources from master DB", dataSources.size());
    }

    /** Register a new tenant at runtime (called by TenantAdminController). */
    public void addTenant(TenantConfig config) {
        if (activePools.containsKey(config.getTenantId())) {
            throw new TenantAlreadyExistsException(config.getTenantId());
        }
        HikariDataSource ds = buildDataSource(config);
        migrationService.migrateTenant(ds, config.getDbDriverClassName());
        router.addDataSource(config.getTenantId(), ds);
        activePools.put(config.getTenantId(), ds);
        dialectRegistry.register(config.getTenantId(), config.getDbDriverClassName());
        log.info("Added tenant datasource at runtime: {}", config.getTenantId());
    }

    /** Remove a tenant at runtime (called by TenantAdminController). */
    public void removeTenant(String tenantId) {
        if (!activePools.containsKey(tenantId)) {
            throw new TenantNotFoundException(tenantId);
        }
        router.removeDataSource(tenantId);
        activePools.remove(tenantId);
        log.info("Removed tenant datasource at runtime: {}", tenantId);
    }

    /** Check if tenant datasource is registered. */
    public boolean tenantExists(String tenantId) {
        return activePools.containsKey(tenantId);
    }

    /** Get tenant status from master DB. */
    public TenantStatus getTenantStatus(String tenantId) {
        return masterConfigRepo.findByTenantId(tenantId)
            .map(TenantConfig::getStatus)
            .orElse(null);
    }

    private HikariDataSource buildDataSource(TenantConfig config) {
        HikariConfig hikari = new HikariConfig();
        hikari.setJdbcUrl(config.getDbUrl());
        hikari.setUsername(config.getDbUsername());
        hikari.setPassword(config.getDbPassword());
        hikari.setDriverClassName(config.getDbDriverClassName());
        hikari.setPoolName("hikari-" + config.getTenantId());
        hikari.setMaximumPoolSize(config.getMaxPoolSize());  // default 5
        hikari.setMinimumIdle(1);
        hikari.setMaxLifetime(1800000);     // 30 min
        hikari.setKeepaliveTime(300000);    // 5 min
        hikari.setConnectionTimeout(5000);  // 5 sec — fail fast
        hikari.setLeakDetectionThreshold(30000); // 30 sec
        return new HikariDataSource(hikari);
    }
}
