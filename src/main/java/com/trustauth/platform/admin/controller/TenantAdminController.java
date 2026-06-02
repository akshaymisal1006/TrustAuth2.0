package com.trustauth.platform.admin.controller;

import com.trustauth.platform.admin.dto.TenantOnboardRequest;
import com.trustauth.platform.admin.dto.TenantResponse;
import com.trustauth.platform.common.tenant.entity.TenantConfig;
import com.trustauth.platform.common.tenant.entity.TenantStatus;
import com.trustauth.platform.common.tenant.exception.TenantAlreadyExistsException;
import com.trustauth.platform.common.tenant.exception.TenantNotFoundException;
import com.trustauth.platform.common.tenant.repository.MasterConfigRepository;
import com.trustauth.platform.common.tenant.service.TenantDataSourceManager;
import com.trustauth.platform.event.service.AuthEventPublisher;
import com.trustauth.platform.fido2.config.TenantRelyingPartyResolver;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping("/api/v1/tenants")
@RequiredArgsConstructor
public class TenantAdminController {

    private final MasterConfigRepository masterConfigRepo;
    private final TenantDataSourceManager tenantDataSourceManager;
    private final TenantRelyingPartyResolver rpResolver;
    private final AuthEventPublisher eventPublisher;

    @PostMapping
    public ResponseEntity<TenantResponse> onboardTenant(
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TenantOnboardRequest request) {

        if (masterConfigRepo.existsByTenantId(request.getTenantId())) {
            throw new TenantAlreadyExistsException(request.getTenantId());
        }

        TenantConfig config = new TenantConfig();
        config.setTenantId(request.getTenantId());
        config.setDbUrl(request.getDbUrl());
        config.setDbUsername(request.getDbUsername());
        config.setDbPassword(request.getDbPassword());
        config.setDbDriverClassName("org.postgresql.Driver"); // MVP only
        config.setDbDialect("org.hibernate.dialect.PostgreSQLDialect");
        config.setStatus(TenantStatus.PROVISIONING);
        config.setRpId(request.getRpId());
        config.setRpName(request.getRpName());
        config.setRpOrigins(request.getRpOrigins());
        config.setMaxPoolSize(request.getMaxPoolSize());

        // Save initial state to master DB
        masterConfigRepo.save(config);

        try {
            // Provision datasource and run Flyway migrations
            tenantDataSourceManager.addTenant(config);

            // Mark as active
            masterConfigRepo.updateStatus(config.getTenantId(), TenantStatus.ACTIVE);
            config.setStatus(TenantStatus.ACTIVE);

            eventPublisher.publishTenantProvisioned(config.getTenantId());
            return ResponseEntity.status(HttpStatus.CREATED).body(mapToResponse(config));
        } catch (Exception e) {
            log.error("Failed to onboard tenant {}", request.getTenantId(), e);
            masterConfigRepo.updateStatus(config.getTenantId(), TenantStatus.SUSPENDED);
            throw new RuntimeException("Tenant provisioning failed: " + e.getMessage());
        }
    }

    @GetMapping
    public ResponseEntity<List<TenantResponse>> listTenants() {
        List<TenantResponse> tenants = masterConfigRepo.findAllActiveTenants().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
        return ResponseEntity.ok(tenants);
    }

    @GetMapping("/{tenantId}")
    public ResponseEntity<TenantResponse> getTenant(@PathVariable String tenantId) {
        TenantConfig config = masterConfigRepo.findByTenantId(tenantId)
                .orElseThrow(() -> new TenantNotFoundException(tenantId));
        return ResponseEntity.ok(mapToResponse(config));
    }

    @PostMapping("/{tenantId}/suspend")
    public ResponseEntity<Void> suspendTenant(@PathVariable String tenantId) {
        if (!masterConfigRepo.existsByTenantId(tenantId)) {
            throw new TenantNotFoundException(tenantId);
        }

        masterConfigRepo.updateStatus(tenantId, TenantStatus.SUSPENDED);

        // Evict from active runtime manager so subsequent requests are rejected
        if (tenantDataSourceManager.tenantExists(tenantId)) {
            tenantDataSourceManager.removeTenant(tenantId);
        }
        rpResolver.evictCache(tenantId);
        eventPublisher.publishTenantSuspended(tenantId);

        return ResponseEntity.ok().build();
    }

    @PostMapping("/{tenantId}/activate")
    public ResponseEntity<Void> activateTenant(@PathVariable String tenantId) {
        TenantConfig config = masterConfigRepo.findByTenantId(tenantId)
                .orElseThrow(() -> new TenantNotFoundException(tenantId));

        if (config.getStatus() == TenantStatus.ACTIVE) {
            return ResponseEntity.ok().build(); // Already active
        }

        masterConfigRepo.updateStatus(tenantId, TenantStatus.ACTIVE);
        config.setStatus(TenantStatus.ACTIVE);

        // Re-add to runtime manager
        if (!tenantDataSourceManager.tenantExists(tenantId)) {
            tenantDataSourceManager.addTenant(config);
        }

        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{tenantId}")
    public ResponseEntity<Void> deleteTenant(@PathVariable String tenantId) {
        if (!masterConfigRepo.existsByTenantId(tenantId)) {
            throw new TenantNotFoundException(tenantId);
        }

        if (tenantDataSourceManager.tenantExists(tenantId)) {
            tenantDataSourceManager.removeTenant(tenantId);
        }
        masterConfigRepo.deleteByTenantId(tenantId);
        rpResolver.evictCache(tenantId);
        eventPublisher.publishTenantDeleted(tenantId);

        return ResponseEntity.noContent().build();
    }

    private TenantResponse mapToResponse(TenantConfig config) {
        return TenantResponse.builder()
                .tenantId(config.getTenantId())
                .status(config.getStatus())
                .rpId(config.getRpId())
                .rpName(config.getRpName())
                .rpOrigins(config.getRpOrigins())
                .createdAt(config.getCreatedAt())
                .updatedAt(config.getUpdatedAt())
                .build();
    }
}
