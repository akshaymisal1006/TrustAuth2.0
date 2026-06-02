package com.trustauth.platform.common.tenant.repository;

import com.trustauth.platform.common.tenant.entity.TenantConfig;
import com.trustauth.platform.common.tenant.entity.TenantStatus;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class MasterConfigRepository {

    private final JdbcTemplate masterJdbcTemplate;

    public MasterConfigRepository(@Qualifier("masterJdbcTemplate") JdbcTemplate masterJdbcTemplate) {
        this.masterJdbcTemplate = masterJdbcTemplate;
    }

    public List<TenantConfig> findAllActiveTenants() {
        return masterJdbcTemplate.query(
            "SELECT * FROM tenant_config WHERE status = 'ACTIVE'",
            new TenantConfigRowMapper()
        );
    }

    public Optional<TenantConfig> findByTenantId(String tenantId) {
        List<TenantConfig> results = masterJdbcTemplate.query(
            "SELECT * FROM tenant_config WHERE tenant_id = ?",
            new TenantConfigRowMapper(),
            tenantId
        );
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    public boolean existsByTenantId(String tenantId) {
        Integer count = masterJdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM tenant_config WHERE tenant_id = ?",
            Integer.class, tenantId
        );
        return count != null && count > 0;
    }

    public void save(TenantConfig config) {
        masterJdbcTemplate.update(
            """
            INSERT INTO tenant_config (tenant_id, db_url, db_username, db_password, db_driver, db_dialect,
                status, rp_id, rp_name, rp_origins, max_pool_size)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::text, ?)
            ON CONFLICT (tenant_id) DO UPDATE SET
                db_url = EXCLUDED.db_url, db_username = EXCLUDED.db_username,
                db_password = EXCLUDED.db_password, status = EXCLUDED.status,
                rp_id = EXCLUDED.rp_id, rp_name = EXCLUDED.rp_name,
                rp_origins = EXCLUDED.rp_origins, max_pool_size = EXCLUDED.max_pool_size,
                updated_at = NOW()
            """,
            config.getTenantId(), config.getDbUrl(), config.getDbUsername(),
            config.getDbPassword(), config.getDbDriverClassName(), config.getDbDialect(),
            config.getStatus().name(), config.getRpId(), config.getRpName(),
            toJson(config.getRpOrigins()), config.getMaxPoolSize()
        );
    }

    public void updateStatus(String tenantId, TenantStatus status) {
        masterJdbcTemplate.update(
            "UPDATE tenant_config SET status = ?, updated_at = NOW() WHERE tenant_id = ?",
            status.name(), tenantId
        );
    }

    public void deleteByTenantId(String tenantId) {
        masterJdbcTemplate.update(
            "DELETE FROM tenant_config WHERE tenant_id = ?",
            tenantId
        );
    }

    private String toJson(List<String> list) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(list);
        } catch (Exception e) {
            return "[]";
        }
    }
}
