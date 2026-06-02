package com.trustauth.platform.common.tenant.exception;

import com.trustauth.platform.common.exception.TrustAuthException;

public class UnsupportedDatabaseException extends TrustAuthException {

    public UnsupportedDatabaseException(String driverClassName) {
        super("Database driver '" + driverClassName + "' is not supported. Only PostgreSQL is supported in this version.", 400, "tenant/unsupported-db");
    }
}
