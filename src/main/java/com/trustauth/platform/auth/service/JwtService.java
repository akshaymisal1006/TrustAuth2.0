package com.trustauth.platform.auth.service;

import com.trustauth.platform.auth.config.JwtProperties;
import com.trustauth.platform.auth.exception.TokenExpiredException;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import com.trustauth.platform.auth.exception.TokenInvalidException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

// TrustAuth | Module: auth | Day: 5
// Tool: Kimi K2.6 | Spec: TECH_SPEC_07_AUTH.md
@Slf4j
@Service
public class JwtService {

    private final JwtProperties jwtProperties;
    private PrivateKey privateKey;
    private RSAPublicKey publicKey;

    public JwtService(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
    }

    @PostConstruct
    public void init() {
        this.privateKey = loadPrivateKey(jwtProperties.getPrivateKeyPath());
        this.publicKey = loadPublicKey(jwtProperties.getPublicKeyPath());
    }

    public String sign(UUID userId, String username, String role) {
        Instant now = Instant.now();
        Instant exp = now.plus(jwtProperties.getAccessTokenTtlMinutes(), ChronoUnit.MINUTES);
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(username)
                .claim("userId", userId.toString())
                .claim("role", role)
                .claim("tenant_id", TenantContextHolder.getTenantId())
                .issuer(jwtProperties.getIssuer())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    public String generateToken(UUID userId, Duration ttl, String scope) {
        Instant now = Instant.now();
        Instant exp = now.plusMillis(ttl.toMillis());
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userId.toString())
                .claim("userId", userId.toString())
                .claim("scope", scope)
                .claim("tenant_id", TenantContextHolder.getTenantId())
                .issuer(jwtProperties.getIssuer())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    public Claims verify(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(publicKey)
                    .requireIssuer(jwtProperties.getIssuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (ExpiredJwtException e) {
            throw new TokenExpiredException("JWT has expired", "auth/token-expired");
        } catch (JwtException e) {
            throw new TokenInvalidException("JWT is invalid or malformed", "auth/token-invalid");
        }
    }

    public UUID extractUserId(Claims claims) {
        return UUID.fromString(claims.get("userId", String.class));
    }

    public String extractUsername(Claims claims) {
        return claims.getSubject();
    }

    private PrivateKey loadPrivateKey(String path) {
        try {
            String pem = readPem(path);
            byte[] decoded = Base64.getDecoder().decode(pem);
            KeyFactory factory = KeyFactory.getInstance("RSA");
            return factory.generatePrivate(new PKCS8EncodedKeySpec(decoded));
        } catch (IOException | NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("Failed to load private key from " + path, e);
        }
    }

    public RSAPublicKey getPublicKey() {
        return publicKey;
    }

    private RSAPublicKey loadPublicKey(String path) {
        try {
            String pem = readPem(path);
            byte[] decoded = Base64.getDecoder().decode(pem);
            KeyFactory factory = KeyFactory.getInstance("RSA");
            return (RSAPublicKey) factory.generatePublic(new X509EncodedKeySpec(decoded));
        } catch (IOException | NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("Failed to load public key from " + path, e);
        }
    }

    private String readPem(String path) throws IOException {
        Resource resource = new DefaultResourceLoader().getResource(path);
        try (var is = resource.getInputStream()) {
            String content = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            return content
                    .replaceAll("-----BEGIN (.*?)-----", "")
                    .replaceAll("-----END (.*?)-----", "")
                    .replaceAll("\\s", "");
        }
    }
}
