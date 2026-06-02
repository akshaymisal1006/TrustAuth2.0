package com.trustauth.platform.common.tenant;

public final class TenantKeyPrefix {

    private TenantKeyPrefix() {}

    /**
     * Build a tenant-scoped Redis key.
     * Example: TenantKeyPrefix.key("fido2", "challenge", challengeId)
     * Result:  "acme-corp:fido2:challenge:abc123"
     *
     * Throws TenantNotResolvedException if no tenant context is set.
     */
    public static String key(String... parts) {
        String tenantId = TenantContextHolder.getTenantId();
        return tenantId + ":" + String.join(":", parts);
    }

    /**
     * Null-safe variant for non-critical paths (logging, metrics).
     * Uses "_global" prefix if no tenant context exists.
     */
    public static String keyOrGlobal(String... parts) {
        String tenantId = TenantContextHolder.getTenantIdOrNull();
        String prefix = (tenantId != null) ? tenantId : "_global";
        return prefix + ":" + String.join(":", parts);
    }
}
