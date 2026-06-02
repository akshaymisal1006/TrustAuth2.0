package com.trustauth.platform.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// TrustAuth | Module: user | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_02_USER.md
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RegisterRequest {

    @NotBlank(message = "username is required")
    @Size(min = 3, max = 50, message = "username must be between 3 and 50 characters")
    @Pattern(regexp = "^[a-zA-Z0-9_]+$",
             message = "username must contain only alphanumeric characters and underscores")
    private String username;

    @NotBlank(message = "email is required")
    @Email(message = "must be a valid email address")
    private String email;
}
