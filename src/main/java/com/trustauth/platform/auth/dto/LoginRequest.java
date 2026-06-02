package com.trustauth.platform.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

// TrustAuth | Module: auth | Admin Login Fix
// Option A: password-based login for ADMIN / SUPER_ADMIN roles
@Getter
@Setter
@NoArgsConstructor
public class LoginRequest {

    @NotBlank(message = "Username is required")
    private String username;

    @NotBlank(message = "Password is required")
    private String password;

    /** Optional — admin users may belong to a specific tenant. Leave blank to use master DB. */
    private String tenantId;
}
