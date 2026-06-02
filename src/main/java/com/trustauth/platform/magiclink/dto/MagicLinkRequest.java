package com.trustauth.platform.magiclink.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class MagicLinkRequest {
    @NotBlank(message = "Email is required")
    private String email;
}
