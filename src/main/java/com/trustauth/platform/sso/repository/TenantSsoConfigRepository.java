package com.trustauth.platform.sso.repository;

import com.trustauth.platform.sso.entity.TenantSsoConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TenantSsoConfigRepository extends JpaRepository<TenantSsoConfig, UUID> {

    Optional<TenantSsoConfig> findByTenantIdAndProviderAndEnabledTrue(String tenantId, String provider);

    List<TenantSsoConfig> findByTenantId(String tenantId);
}
