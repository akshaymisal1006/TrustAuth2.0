package com.trustauth.platform.common.tenant.exception;

import com.trustauth.platform.common.exception.TrustAuthException;

public class TenantSuspendedException extends TrustAuthException {

    public TenantSuspendedException() {
        super("Tenant is suspended. Contact administrator.", 403, "tenant/suspended");
    }
}
