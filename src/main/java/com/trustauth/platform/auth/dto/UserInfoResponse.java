package com.trustauth.platform.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// TrustAuth | Module: auth | Day: 5
// Tool: Kimi K2.6 | Spec: TECH_SPEC_07_AUTH.md
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserInfoResponse {

    private UUID userId;
    private String username;
    private String email;
    private String status;
}
