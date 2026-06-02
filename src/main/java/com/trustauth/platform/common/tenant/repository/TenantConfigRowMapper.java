package com.trustauth.platform.common.tenant.repository;

import com.trustauth.platform.common.tenant.entity.TenantConfig;
import com.trustauth.platform.common.tenant.entity.TenantStatus;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class TenantConfigRowMapper implements RowMapper<TenantConfig> {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public TenantConfig mapRow(ResultSet rs, int rowNum) throws SQLException {
        TenantConfig config = new TenantConfig();
        config.setTenantId(rs.getString("tenant_id"));
        config.setDbUrl(rs.getString("db_url"));
        config.setDbUsername(rs.getString("db_username"));
        config.setDbPassword(rs.getString("db_password"));
        config.setDbDriverClassName(rs.getString("db_driver"));
        config.setDbDialect(rs.getString("db_dialect"));
        config.setStatus(TenantStatus.valueOf(rs.getString("status")));
        config.setRpId(rs.getString("rp_id"));
        config.setRpName(rs.getString("rp_name"));
        config.setMaxPoolSize(rs.getInt("max_pool_size"));
        config.setCreatedAt(rs.getTimestamp("created_at").toInstant());
        config.setUpdatedAt(rs.getTimestamp("updated_at").toInstant());

        // Parse rp_origins JSON array
        try {
            String originsJson = rs.getString("rp_origins");
            config.setRpOrigins(MAPPER.readValue(originsJson, new TypeReference<List<String>>() {}));
        } catch (Exception e) {
            config.setRpOrigins(List.of());
        }

        return config;
    }
}
