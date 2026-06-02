package com.trustauth.platform.sso.entity;

import com.trustauth.platform.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "tenant_sso_configs",
       uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "provider"}))
@Getter
@Setter
public class TenantSsoConfig extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "provider", nullable = false, length = 50)
    private String provider;

    @Column(name = "client_id", nullable = false, length = 255)
    private String clientId;

    @Column(name = "client_secret", nullable = false, length = 500)
    private String clientSecret;

    @Column(name = "issuer_uri", length = 500)
    private String issuerUri;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "enforced", nullable = false)
    private boolean enforced = false;

    @Column(name = "allowed_domains", length = 500)
    private String allowedDomains;
}
