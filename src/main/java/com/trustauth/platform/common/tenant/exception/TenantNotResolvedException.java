package com.trustauth.platform.common.tenant.exception;

import com.trustauth.platform.common.exception.ValidationException;

public class TenantNotResolvedException extends ValidationException {

    public TenantNotResolvedException() {
        super("Tenant ID could not be resolved from request. Provide X-Tenant-ID header or authenticated JWT with tenant_id claim.", "tenant/not-resolved");
    }
}
