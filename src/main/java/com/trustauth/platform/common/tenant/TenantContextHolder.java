package com.trustauth.platform.common.tenant;

import com.trustauth.platform.common.tenant.exception.TenantNotResolvedException;

import java.util.regex.Pattern;

public final class TenantContextHolder {

    private TenantContextHolder() {}

    // InheritableThreadLocal so @Async tasks inherit tenant context
    private static final InheritableThreadLocal<String> CONTEXT = new InheritableThreadLocal<>();

    // Tenant ID format: lowercase alphanumeric + hyphens + underscores, 3-64 chars
    private static final Pattern TENANT_ID_PATTERN =
        Pattern.compile("^[a-z0-9][a-z0-9\\-_]{1,62}[a-z0-9]$");

    public static void setTenantId(String tenantId) {
        if (tenantId == null || !TENANT_ID_PATTERN.matcher(tenantId).matches()) {
            throw new TenantNotResolvedException();
        }
        CONTEXT.set(tenantId);
    }

    /** Returns tenant ID. Throws TenantNotResolvedException if not set. */
    public static String getTenantId() {
        String id = CONTEXT.get();
        if (id == null) {
            throw new TenantNotResolvedException();
        }
        return id;
    }

    /** Returns tenant ID or null. Use for non-critical paths (events, logging). */
    public static String getTenantIdOrNull() {
        return CONTEXT.get();
    }

    /** MUST be called in finally blocks. Failure causes tenant impersonation. */
    public static void clear() {
        CONTEXT.remove();
    }
}
