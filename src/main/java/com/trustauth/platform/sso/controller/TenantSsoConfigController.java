package com.trustauth.platform.sso.controller;

import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.sso.entity.TenantSsoConfig;
import com.trustauth.platform.sso.repository.TenantSsoConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/sso")
@RequiredArgsConstructor
public class TenantSsoConfigController {

    private final TenantSsoConfigRepository repo;

    @GetMapping
    public ResponseEntity<List<TenantSsoConfig>> list() {
        String tenantId = TenantContextHolder.getTenantIdOrNull();
        return ResponseEntity.ok(repo.findByTenantId(tenantId));
    }

    @PostMapping
    public ResponseEntity<TenantSsoConfig> create(@RequestBody TenantSsoConfig config) {
        config.setTenantId(TenantContextHolder.getTenantIdOrNull());
        return ResponseEntity.status(201).body(repo.save(config));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        repo.deleteById(id);
        return ResponseEntity.noContent().build();
    }
}
