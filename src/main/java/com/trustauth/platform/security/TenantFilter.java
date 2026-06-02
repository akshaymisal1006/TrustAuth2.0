package com.trustauth.platform.security;

import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.common.tenant.entity.TenantStatus;
import com.trustauth.platform.common.tenant.exception.*;
import com.trustauth.platform.common.tenant.service.TenantDataSourceManager;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@RequiredArgsConstructor
public class TenantFilter extends OncePerRequestFilter {

    private static final String TENANT_HEADER = "X-Tenant-ID";
    private final TenantDataSourceManager tenantDataSourceManager;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator")
            || path.startsWith("/api/v1/tenants")   // Admin API — uses master DB directly
            || path.equals("/api/v1/auth/login")    // Pre-auth — no tenant context yet
            || path.equals("/api/v1/auth/login/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                     HttpServletResponse response,
                                     FilterChain filterChain)
            throws ServletException, IOException {
        try {
            String tenantId = resolveAndValidateTenant(request);
            TenantContextHolder.setTenantId(tenantId);
            MDC.put("tenantId", tenantId);

            filterChain.doFilter(request, response);
        } finally {
            MDC.remove("tenantId");
            TenantContextHolder.clear();
        }
    }

    private String resolveAndValidateTenant(HttpServletRequest request) {
        String headerTenantId = request.getHeader(TENANT_HEADER);

        // For MVP: resolve from header only.
        // JWT tenant_id extraction is handled after JwtAuthFilter runs.
        // TenantFilter runs BEFORE JwtAuthFilter, so JWT isn't parsed yet.
        // POST-MVP: Extract tenant from JWT and compare with header.
        if (headerTenantId == null || headerTenantId.isBlank()) {
            throw new TenantNotResolvedException();
        }

        String tenantId = headerTenantId.trim().toLowerCase();

        // Validate tenant exists in the system
        if (!tenantDataSourceManager.tenantExists(tenantId)) {
            throw new TenantNotFoundException(tenantId);
        }

        // Check tenant status
        TenantStatus status = tenantDataSourceManager.getTenantStatus(tenantId);
        if (status == TenantStatus.SUSPENDED) {
            throw new TenantSuspendedException();
        }
        if (status == TenantStatus.PROVISIONING || status == TenantStatus.DEPROVISIONING) {
            throw new TenantNotFoundException(tenantId);  // Treat as not found
        }

        return tenantId;
    }
}
