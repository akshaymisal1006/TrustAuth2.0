package com.trustauth.platform.magiclink.controller;

import com.trustauth.platform.magiclink.service.MagicLinkService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth/magic-link")
@RequiredArgsConstructor
public class MagicLinkController {

    private final MagicLinkService magicLinkService;

    @PostMapping
    public ResponseEntity<Map<String, String>> requestMagicLink(
            @RequestBody Map<String, String> body) {
        magicLinkService.sendMagicLink(body.get("email"));
        return ResponseEntity.accepted().body(
                Map.of("message", "If this email is registered, a sign-in link has been sent")
        );
    }

    @GetMapping("/verify")
    public ResponseEntity<Map<String, String>> verifyMagicLink(
            @RequestParam String token) {
        try {
            String setupToken = magicLinkService.verifyToken(token);
            return ResponseEntity.ok(Map.of(
                    "setupToken", setupToken,
                    "message", "Token verified. Please register your FIDO2 credential.",
                    "nextStep", "/api/v1/fido2/register/options"
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(410).body(
                    Map.of("error", "magic_link_expired",
                           "message", "This link has expired or already been used")
            );
        }
    }
}
