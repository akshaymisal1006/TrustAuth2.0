package com.trustauth.platform.common.tenant.exception;

import com.trustauth.platform.common.exception.TrustAuthException;

public class TenantAlreadyExistsException extends TrustAuthException {

    public TenantAlreadyExistsException(String tenantId) {
        super("Tenant '" + tenantId + "' already exists", 409, "tenant/already-exists");
    }
}
