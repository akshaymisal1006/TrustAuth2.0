package com.trustauth.platform.magiclink.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class MagicLinkVerifyResponse {
    private String setupToken;
    private String message;
    private String nextStep;
}
