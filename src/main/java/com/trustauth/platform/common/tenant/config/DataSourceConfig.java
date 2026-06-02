package com.trustauth.platform.common.tenant.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.flywaydb.core.Flyway;

import jakarta.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import java.util.Map;

@Configuration
public class DataSourceConfig {

    // ─── Master DataSource (always PostgreSQL, TrustAuth-owned) ───

    @Bean
    @ConfigurationProperties("spring.master-datasource")
    public org.springframework.boot.autoconfigure.jdbc.DataSourceProperties masterDataSourceProperties() {
        return new org.springframework.boot.autoconfigure.jdbc.DataSourceProperties();
    }

    @Bean
    public DataSource masterDataSource() {
        return masterDataSourceProperties().initializeDataSourceBuilder().build();
    }

    @Bean
    public JdbcTemplate masterJdbcTemplate(@Qualifier("masterDataSource") DataSource ds) {
        return new JdbcTemplate(ds);
    }

    // ─── Master Flyway (runs master schema migrations at startup) ───

    @Bean(initMethod = "migrate")
    public Flyway masterFlyway(@Qualifier("masterDataSource") DataSource masterDs) {
        return Flyway.configure()
            .dataSource(masterDs)
            .locations("classpath:db/migration/master")
            .baselineOnMigrate(true)
            .load();
    }

    // ─── Tenant DataSource Router (dynamic per-request routing) ───
    // IMPORTANT: AbstractRoutingDataSource requires at least a defaultTargetDataSource at bean creation.
    // We point it to masterDataSource as a placeholder. TenantDataSourceManager.initTenants()
    // (called via @PostConstruct) will register actual tenant pools immediately after boot.

    @Bean
    public TenantDataSourceRouter tenantDataSourceRouter(
            @Qualifier("masterDataSource") DataSource masterDataSource) {
        TenantDataSourceRouter router = new TenantDataSourceRouter();
        router.setTargetDataSources(java.util.Collections.emptyMap());
        router.setDefaultTargetDataSource(masterDataSource); // Placeholder — overridden by TenantDataSourceManager
        router.afterPropertiesSet();
        return router;
    }

    @Bean
    @Primary
    public DataSource dataSource(TenantDataSourceRouter router) {
        return router;
    }

    // ─── Dialect-specific EntityManagerFactory beans ───
    // Each is configured for a different SQL dialect but uses the same routing DataSource.
    // The RoutingEntityManagerFactory delegates createEntityManager() to the correct one.

    @Bean
    public LocalContainerEntityManagerFactoryBean postgresEntityManagerFactory(
            @Qualifier("dataSource") DataSource dataSource) {
        return buildEmf(dataSource, "org.hibernate.dialect.PostgreSQLDialect", "postgres-emf");
    }

    @Bean
    public LocalContainerEntityManagerFactoryBean mysqlEntityManagerFactory(
            @Qualifier("dataSource") DataSource dataSource) {
        return buildEmf(dataSource, "org.hibernate.dialect.MySQLDialect", "mysql-emf");
    }

    @Bean
    public LocalContainerEntityManagerFactoryBean oracleEntityManagerFactory(
            @Qualifier("dataSource") DataSource dataSource) {
        return buildEmf(dataSource, "org.hibernate.dialect.OracleDialect", "oracle-emf");
    }

    private LocalContainerEntityManagerFactoryBean buildEmf(DataSource dataSource,
                                                               String dialectClass,
                                                               String persistenceUnitName) {
        LocalContainerEntityManagerFactoryBean em = new LocalContainerEntityManagerFactoryBean();
        em.setDataSource(dataSource);
        em.setPackagesToScan("com.trustauth.platform");
        em.setPersistenceUnitName(persistenceUnitName);
        em.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        em.setJpaPropertyMap(Map.of(
            "hibernate.hbm2ddl.auto", "none",
            "hibernate.format_sql", "true",
            "hibernate.jdbc.time_zone", "UTC",
            "hibernate.dialect", dialectClass
        ));
        return em;
    }

    // ─── Routing EntityManagerFactory (Primary — delegates per tenant dialect) ───

    @Bean
    @Primary
    public EntityManagerFactory entityManagerFactory(
            @Qualifier("postgresEntityManagerFactory") LocalContainerEntityManagerFactoryBean postgresEmfBean,
            @Qualifier("mysqlEntityManagerFactory") LocalContainerEntityManagerFactoryBean mysqlEmfBean,
            @Qualifier("oracleEntityManagerFactory") LocalContainerEntityManagerFactoryBean oracleEmfBean,
            TenantDialectRegistry dialectRegistry) {

        // Force initialization of the underlying EntityManagerFactory objects
        EntityManagerFactory postgresEmf = postgresEmfBean.getObject();
        EntityManagerFactory mysqlEmf = mysqlEmfBean.getObject();
        EntityManagerFactory oracleEmf = oracleEmfBean.getObject();

        if (postgresEmf == null || mysqlEmf == null || oracleEmf == null) {
            throw new IllegalStateException("Dialect-specific EntityManagerFactory beans failed to initialize");
        }

        return new RoutingEntityManagerFactory(postgresEmf, mysqlEmf, oracleEmf, dialectRegistry);
    }

    // ─── Transaction Manager (uses the routing EMF) ───

    @Bean
    @Primary
    public PlatformTransactionManager transactionManager(
            @Qualifier("entityManagerFactory") EntityManagerFactory emf) {
        return new JpaTransactionManager(emf);
    }
}
