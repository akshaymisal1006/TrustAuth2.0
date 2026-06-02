package com.trustauth.platform.admin.dto;

import com.trustauth.platform.common.tenant.entity.TenantStatus;
import lombok.Builder;
import lombok.Data;
import java.time.Instant;
import java.util.List;

@Data
@Builder
public class TenantResponse {
    private String tenantId;
    private TenantStatus status;
    private String rpId;
    private String rpName;
    private List<String> rpOrigins;
    private Instant createdAt;
    private Instant updatedAt;
}
