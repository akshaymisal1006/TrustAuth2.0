package com.trustauth.platform.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import java.util.List;

@Data
public class TenantOnboardRequest {
    @NotBlank
    @Pattern(regexp = "^[a-z0-9][a-z0-9\\-]{1,62}[a-z0-9]$")
    private String tenantId;

    @NotBlank
    private String dbUrl;

    @NotBlank
    private String dbUsername;

    @NotBlank
    private String dbPassword;

    @NotBlank
    private String rpId;

    @NotBlank
    private String rpName;

    private List<String> rpOrigins = List.of();

    private int maxPoolSize = 5;
}
