package com.trustauth.platform.common.tenant.exception;

import com.trustauth.platform.common.exception.ResourceNotFoundException;

public class TenantNotFoundException extends ResourceNotFoundException {

    public TenantNotFoundException(String tenantId) {
        super("Tenant '" + tenantId + "' not found", "tenant/not-found");
    }
}
