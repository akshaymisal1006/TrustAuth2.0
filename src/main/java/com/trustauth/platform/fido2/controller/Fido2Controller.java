package com.trustauth.platform.fido2.controller;

import com.trustauth.platform.fido2.dto.LoginOptionsRequest;
import com.trustauth.platform.fido2.dto.LoginOptionsResponse;
import com.trustauth.platform.fido2.dto.LoginVerifyRequest;
import com.trustauth.platform.fido2.dto.LoginVerifyResponse;
import com.trustauth.platform.fido2.dto.RegisterOptionsRequest;
import com.trustauth.platform.fido2.dto.RegisterOptionsResponse;
import com.trustauth.platform.fido2.dto.RegisterVerifyRequest;
import com.trustauth.platform.fido2.dto.RegisterVerifyResponse;
import com.trustauth.platform.fido2.service.Fido2LoginService;
import com.trustauth.platform.fido2.service.Fido2RegisterService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// TrustAuth | Module: fido2 | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_27_RISK_P4_DEVICE_FINGERPRINT.md
@RestController
@RequestMapping("/api/v1/fido2")
@RequiredArgsConstructor
public class Fido2Controller {

    private final Fido2RegisterService registerService;
    private final Fido2LoginService loginService;

    @PostMapping("/register/options")
    public ResponseEntity<RegisterOptionsResponse> registerOptions(@RequestBody @Valid RegisterOptionsRequest request) {
        return ResponseEntity.ok(registerService.generateOptions(request));
    }

    @PostMapping("/register/verify")
    public ResponseEntity<RegisterVerifyResponse> registerVerify(@RequestBody @Valid RegisterVerifyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(registerService.verifyAttestation(request));
    }

    @PostMapping("/login/options")
    public ResponseEntity<LoginOptionsResponse> loginOptions(@RequestBody @Valid LoginOptionsRequest request) {
        return ResponseEntity.ok(loginService.generateOptions(request));
    }

    @PostMapping("/login/verify")
    public ResponseEntity<LoginVerifyResponse> loginVerify(
            @RequestBody @Valid LoginVerifyRequest request,
            HttpServletRequest httpRequest) {
        String ipAddress      = getClientIp(httpRequest);
        String userAgent      = httpRequest.getHeader("User-Agent");
        String acceptLanguage = httpRequest.getHeader("Accept-Language");
        String acceptEncoding = httpRequest.getHeader("Accept-Encoding");
        return ResponseEntity.ok(loginService.verifyAssertion(
                request, ipAddress, userAgent, acceptLanguage, acceptEncoding));
    }

    private String getClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp;
        }
        return request.getRemoteAddr();
    }
}
