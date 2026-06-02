package com.trustauth.platform.auth.controller;

import com.trustauth.platform.auth.service.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.List;
import java.util.Map;

// TrustAuth | Module: auth | Phase 2
// Tool: Kimi K2.6 | Spec: TECH_SPEC_14_PERFORMANCE.md
@RestController
@RequiredArgsConstructor
public class JwksController {

    private final JwtService jwtService;

    @GetMapping("/api/v1/.well-known/jwks.json")
    public ResponseEntity<Map<String, Object>> getJwks() {
        RSAPublicKey publicKey = jwtService.getPublicKey();
        byte[] nBytes = publicKey.getModulus().toByteArray();
        if (nBytes.length > 0 && nBytes[0] == 0) {
            byte[] tmp = new byte[nBytes.length - 1];
            System.arraycopy(nBytes, 1, tmp, 0, tmp.length);
            nBytes = tmp;
        }
        String n = Base64.getUrlEncoder().withoutPadding().encodeToString(nBytes);
        String e = Base64.getUrlEncoder().withoutPadding().encodeToString(publicKey.getPublicExponent().toByteArray());

        Map<String, Object> jwk = Map.of(
                "kty", "RSA",
                "use", "sig",
                "alg", "RS256",
                "kid", "trustauth-key-1",
                "n", n,
                "e", e
        );

        return ResponseEntity.ok(Map.of("keys", List.of(jwk)));
    }
}
