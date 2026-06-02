package com.trustauth.platform.common.tenant.exception;

import com.trustauth.platform.common.exception.TrustAuthException;

public class TenantMismatchException extends TrustAuthException {

    public TenantMismatchException() {
        super("X-Tenant-ID header does not match JWT tenant_id claim.", 403, "tenant/mismatch");
    }
}
