package com.trustauth.platform.fido2.config;

import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.common.tenant.entity.TenantConfig;
import com.trustauth.platform.common.tenant.exception.TenantNotFoundException;
import com.trustauth.platform.common.tenant.repository.MasterConfigRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class TenantRelyingPartyResolver {

    private final MasterConfigRepository masterConfigRepo;
    private final ConcurrentHashMap<String, RelyingPartyConfig> rpCache = new ConcurrentHashMap<>();

    /** Get RP ID for current tenant (e.g., "acme.trustauth.io"). */
    public String getRpId() {
        return getConfig().rpId();
    }

    /** Get RP name for current tenant (e.g., "Acme Corp"). */
    public String getRpName() {
        return getConfig().rpName();
    }

    /** Get allowed origins for current tenant (e.g., ["https://acme.trustauth.io"]). */
    public Set<String> getAllowedOrigins() {
        return Set.copyOf(getConfig().origins());
    }

    /** Evict cache on tenant config update (called by TenantAdminController). */
    public void evictCache(String tenantId) {
        rpCache.remove(tenantId);
        log.info("Evicted RP cache for tenant: {}", tenantId);
    }

    private RelyingPartyConfig getConfig() {
        String tenantId = TenantContextHolder.getTenantId();
        return rpCache.computeIfAbsent(tenantId, this::loadRpConfig);
    }

    private RelyingPartyConfig loadRpConfig(String tenantId) {
        TenantConfig tc = masterConfigRepo.findByTenantId(tenantId)
            .orElseThrow(() -> new TenantNotFoundException(tenantId));
        return new RelyingPartyConfig(tc.getRpId(), tc.getRpName(), tc.getRpOrigins());
    }

    public record RelyingPartyConfig(String rpId, String rpName, List<String> origins) {}
}
