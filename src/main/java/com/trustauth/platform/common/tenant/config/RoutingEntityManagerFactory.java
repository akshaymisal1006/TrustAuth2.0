package com.trustauth.platform.common.tenant.config;

import com.trustauth.platform.common.tenant.TenantContextHolder;
import jakarta.persistence.Cache;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceUnitUtil;
import jakarta.persistence.Query;
import jakarta.persistence.SynchronizationType;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.metamodel.Metamodel;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class RoutingEntityManagerFactory implements EntityManagerFactory {

    private final EntityManagerFactory postgresEmf;
    private final EntityManagerFactory mysqlEmf;
    private final EntityManagerFactory oracleEmf;
    private final TenantDialectRegistry dialectRegistry;

    public RoutingEntityManagerFactory(EntityManagerFactory postgresEmf,
                                        EntityManagerFactory mysqlEmf,
                                        EntityManagerFactory oracleEmf,
                                        TenantDialectRegistry dialectRegistry) {
        this.postgresEmf = postgresEmf;
        this.mysqlEmf = mysqlEmf;
        this.oracleEmf = oracleEmf;
        this.dialectRegistry = dialectRegistry;
    }

    private EntityManagerFactory resolveEmf() {
        String tenantId = TenantContextHolder.getTenantIdOrNull();
        if (tenantId == null) {
            return postgresEmf; // Default during startup
        }
        return switch (dialectRegistry.resolve(tenantId)) {
            case MYSQL -> mysqlEmf;
            case ORACLE -> oracleEmf;
            case POSTGRESQL -> postgresEmf;
        };
    }

    @Override
    public EntityManager createEntityManager() {
        return resolveEmf().createEntityManager();
    }

    @Override
    public EntityManager createEntityManager(Map map) {
        return resolveEmf().createEntityManager(map);
    }

    @Override
    public EntityManager createEntityManager(SynchronizationType synchronizationType) {
        return resolveEmf().createEntityManager(synchronizationType);
    }

    @Override
    public EntityManager createEntityManager(SynchronizationType synchronizationType, Map map) {
        return resolveEmf().createEntityManager(synchronizationType, map);
    }

    @Override
    public CriteriaBuilder getCriteriaBuilder() {
        return resolveEmf().getCriteriaBuilder();
    }

    @Override
    public Metamodel getMetamodel() {
        return postgresEmf.getMetamodel();
    }

    @Override
    public boolean isOpen() {
        return postgresEmf.isOpen() && mysqlEmf.isOpen() && oracleEmf.isOpen();
    }

    @Override
    public void close() {
        postgresEmf.close();
        mysqlEmf.close();
        oracleEmf.close();
    }

    @Override
    public Map<String, Object> getProperties() {
        return postgresEmf.getProperties();
    }

    @Override
    public Cache getCache() {
        return postgresEmf.getCache();
    }

    @Override
    public PersistenceUnitUtil getPersistenceUnitUtil() {
        return postgresEmf.getPersistenceUnitUtil();
    }

    @Override
    public void addNamedQuery(String name, Query query) {
        postgresEmf.addNamedQuery(name, query);
    }

    @Override
    public <T> T unwrap(Class<T> cls) {
        return postgresEmf.unwrap(cls);
    }

    @Override
    public <T> void addNamedEntityGraph(String graphName, jakarta.persistence.EntityGraph<T> entityGraph) {
        postgresEmf.addNamedEntityGraph(graphName, entityGraph);
    }
}
