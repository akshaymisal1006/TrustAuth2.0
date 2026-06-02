package com.trustauth.platform.common.tenant.config;

import com.trustauth.platform.common.tenant.TenantContextHolder;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

import javax.sql.DataSource;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class TenantDataSourceRouter extends AbstractRoutingDataSource {

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    @Override
    protected Object determineCurrentLookupKey() {
        // Returns null during startup → falls back to defaultTargetDataSource
        return TenantContextHolder.getTenantIdOrNull();
    }

    /**
     * Thread-safe registration of a new tenant datasource.
     * Uses write lock to prevent concurrent modification during addDataSource.
     */
    public void addDataSource(String tenantId, DataSource dataSource) {
        lock.writeLock().lock();
        try {
            Map<Object, Object> currentSources = new HashMap<>(getResolvedDataSources());
            currentSources.put(tenantId, dataSource);
            super.setTargetDataSources(Collections.unmodifiableMap(currentSources));
            super.afterPropertiesSet();
            log.info("Registered datasource for tenant: {}", tenantId);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Thread-safe removal of a tenant datasource.
     * Closes the HikariCP pool to release connections.
     */
    public void removeDataSource(String tenantId) {
        lock.writeLock().lock();
        try {
            Map<Object, Object> currentSources = new HashMap<>(getResolvedDataSources());
            DataSource removed = (DataSource) currentSources.remove(tenantId);
            if (removed instanceof HikariDataSource hikari) {
                hikari.close();
            }
            super.setTargetDataSources(Collections.unmodifiableMap(currentSources));
            super.afterPropertiesSet();
            log.info("Removed datasource for tenant: {}", tenantId);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Map<Object, DataSource> getActiveTenants() {
        lock.readLock().lock();
        try {
            return Map.copyOf(getResolvedDataSources());
        } finally {
            lock.readLock().unlock();
        }
    }
}
