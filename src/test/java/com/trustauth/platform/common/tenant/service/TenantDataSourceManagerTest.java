package com.trustauth.platform.common.tenant.service;

import com.trustauth.platform.common.tenant.config.TenantDataSourceRouter;
import com.trustauth.platform.common.tenant.entity.TenantConfig;
import com.trustauth.platform.common.tenant.entity.TenantStatus;
import com.trustauth.platform.common.tenant.exception.TenantAlreadyExistsException;
import com.trustauth.platform.common.tenant.exception.TenantNotFoundException;
import com.trustauth.platform.common.tenant.repository.MasterConfigRepository;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TenantDataSourceManagerTest {

    @Mock
    private MasterConfigRepository masterConfigRepo;

    @Mock
    private TenantDataSourceRouter router;

    @Mock
    private TenantMigrationService migrationService;

    @InjectMocks
    private TenantDataSourceManager manager;

    private TenantConfig config1;

    @BeforeEach
    void setUp() {
        config1 = new TenantConfig();
        config1.setTenantId("tenant1");
        config1.setDbUrl("jdbc:postgresql://localhost:5432/tenant1");
        config1.setDbUsername("user");
        config1.setDbPassword("pass");
        config1.setDbDriverClassName("org.postgresql.Driver");
        config1.setStatus(TenantStatus.ACTIVE);
    }

    @Test
    @DisplayName("initTenants loads all active tenants and triggers migration")
    void initTenants() {
        when(masterConfigRepo.findAllActiveTenants()).thenReturn(List.of(config1));

        manager.initTenants();

        verify(migrationService).migrateTenant(any(HikariDataSource.class), eq("org.postgresql.Driver"));
        verify(router).setTargetDataSources(anyMap());
        verify(router).setDefaultTargetDataSource(any(HikariDataSource.class));
        verify(router).afterPropertiesSet();
        
        assertThat(manager.tenantExists("tenant1")).isTrue();
    }

    @Test
    @DisplayName("addTenant adds new pool at runtime")
    void addTenant() {
        manager.addTenant(config1);

        verify(migrationService).migrateTenant(any(HikariDataSource.class), eq("org.postgresql.Driver"));
        verify(router).addDataSource(eq("tenant1"), any(HikariDataSource.class));
        assertThat(manager.tenantExists("tenant1")).isTrue();
    }

    @Test
    @DisplayName("addTenant throws when tenant already exists")
    void addTenant_alreadyExists_throws() {
        manager.addTenant(config1); // Add first time

        assertThatThrownBy(() -> manager.addTenant(config1))
                .isInstanceOf(TenantAlreadyExistsException.class);
    }

    @Test
    @DisplayName("removeTenant removes pool")
    void removeTenant() {
        manager.addTenant(config1); // Add first time
        
        manager.removeTenant("tenant1");

        verify(router).removeDataSource("tenant1");
        assertThat(manager.tenantExists("tenant1")).isFalse();
    }

    @Test
    @DisplayName("removeTenant throws when not found")
    void removeTenant_notFound_throws() {
        assertThatThrownBy(() -> manager.removeTenant("unknown-tenant"))
                .isInstanceOf(TenantNotFoundException.class);
    }

    @Test
    @DisplayName("getTenantStatus delegates to repository")
    void getTenantStatus() {
        when(masterConfigRepo.findByTenantId("tenant1")).thenReturn(Optional.of(config1));

        TenantStatus status = manager.getTenantStatus("tenant1");

        assertThat(status).isEqualTo(TenantStatus.ACTIVE);
    }
}
