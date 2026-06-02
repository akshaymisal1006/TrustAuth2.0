package com.trustauth.platform.common.config;

import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Seeds a default SUPER_ADMIN account on first startup if none exists.
 * Runs within the "client_alpha" tenant context (default PostgreSQL demo tenant).
 * Default credentials: admin / admin — change these in production.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminSeeder implements ApplicationRunner {

    private static final String DEFAULT_TENANT = "client_alpha";

    private final UserService userService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            TenantContextHolder.setTenantId(DEFAULT_TENANT);
            userService.seedSuperAdmin();
            log.info("AdminSeeder: SUPER_ADMIN seed check complete in tenant '{}' (default: admin/admin)", DEFAULT_TENANT);
        } catch (Exception e) {
            log.warn("AdminSeeder: Could not seed SUPER_ADMIN in tenant '{}': {}", DEFAULT_TENANT, e.getMessage());
        } finally {
            TenantContextHolder.clear();
        }
    }
}
