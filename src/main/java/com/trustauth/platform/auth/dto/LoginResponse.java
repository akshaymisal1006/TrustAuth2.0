package com.trustauth.platform.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// TrustAuth | Module: auth | Admin Login Fix
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoginResponse {

    private String accessToken;
    private String refreshToken;
    private int    expiresIn;
    private String tokenType;
    private String username;
    private String tenantId;
    private String role;
}
