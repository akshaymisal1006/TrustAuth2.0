package com.trustauth.platform.common.tenant.config;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

@Component
public class TenantDialectRegistry {

    public enum DialectFamily { POSTGRESQL, MYSQL, ORACLE }

    private final ConcurrentHashMap<String, DialectFamily> registry = new ConcurrentHashMap<>();

    public void register(String tenantId, String driverClassName) {
        DialectFamily family = switch (driverClassName) {
            case "com.mysql.cj.jdbc.Driver" -> DialectFamily.MYSQL;
            case "oracle.jdbc.OracleDriver" -> DialectFamily.ORACLE;
            default -> DialectFamily.POSTGRESQL;
        };
        registry.put(tenantId, family);
    }

    public DialectFamily resolve(String tenantId) {
        return registry.getOrDefault(tenantId, DialectFamily.POSTGRESQL);
    }
}
