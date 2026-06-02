package com.trustauth.platform.auth.service;

import com.trustauth.platform.auth.config.JwtProperties;
import com.trustauth.platform.auth.exception.TokenExpiredException;
import com.trustauth.platform.auth.exception.TokenInvalidException;
import com.trustauth.platform.common.tenant.TenantContextHolder;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for JwtService — verifies RSA signing, validation, expiration parsing,
 * and multi-tenant claim inclusion. Uses dynamically generated RSA keys for isolation.
 */
@ExtendWith(MockitoExtension.class)
class JwtServiceTest {

    private static String privateKeyPath;
    private static String publicKeyPath;
    private static String otherPrivateKeyPath; // For tampered signature testing

    private JwtService jwtService;
    private JwtService tamperedJwtService;

    @BeforeAll
    static void generateKeys() throws Exception {
        Path tempDir = Files.createTempDirectory("jwt-keys");
        
        // KeyPair 1 (Valid)
        KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
        keyGen.initialize(2048);
        KeyPair pair1 = keyGen.generateKeyPair();
        
        String privPem = "-----BEGIN PRIVATE KEY-----\n" +
                Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(pair1.getPrivate().getEncoded()) +
                "\n-----END PRIVATE KEY-----\n";
        String pubPem = "-----BEGIN PUBLIC KEY-----\n" +
                Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(pair1.getPublic().getEncoded()) +
                "\n-----END PUBLIC KEY-----\n";
                
        Path privFile = tempDir.resolve("private.pem");
        Path pubFile = tempDir.resolve("public.pem");
        Files.writeString(privFile, privPem);
        Files.writeString(pubFile, pubPem);
        
        privateKeyPath = "file:" + privFile.toAbsolutePath().toString();
        publicKeyPath = "file:" + pubFile.toAbsolutePath().toString();

        // KeyPair 2 (For tampered token test)
        KeyPair pair2 = keyGen.generateKeyPair();
        String otherPrivPem = "-----BEGIN PRIVATE KEY-----\n" +
                Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(pair2.getPrivate().getEncoded()) +
                "\n-----END PRIVATE KEY-----\n";
        Path otherPrivFile = tempDir.resolve("other-private.pem");
        Files.writeString(otherPrivFile, otherPrivPem);
        otherPrivateKeyPath = "file:" + otherPrivFile.toAbsolutePath().toString();
    }

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId("test-tenant");

        JwtProperties properties = new JwtProperties();
        properties.setIssuer("trustauth");
        properties.setAccessTokenTtlMinutes(15);
        properties.setPrivateKeyPath(privateKeyPath);
        properties.setPublicKeyPath(publicKeyPath);

        jwtService = new JwtService(properties);
        jwtService.init();

        JwtProperties tamperedProperties = new JwtProperties();
        tamperedProperties.setIssuer("trustauth");
        tamperedProperties.setAccessTokenTtlMinutes(15);
        tamperedProperties.setPrivateKeyPath(otherPrivateKeyPath); // Signed with a different key
        tamperedProperties.setPublicKeyPath(publicKeyPath);
        
        tamperedJwtService = new JwtService(tamperedProperties);
        tamperedJwtService.init();
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("Sign and Verify successfully extracts claims")
    void signAndVerify_success() {
        UUID userId = UUID.randomUUID();
        
        String token = jwtService.sign(userId, "testuser", "USER");
        
        assertThat(token).isNotBlank();
        
        Claims claims = jwtService.verify(token);
        
        assertThat(claims.getSubject()).isEqualTo("testuser");
        assertThat(claims.get("userId", String.class)).isEqualTo(userId.toString());
        assertThat(claims.get("role", String.class)).isEqualTo("USER");
        assertThat(claims.get("tenant_id", String.class)).isEqualTo("test-tenant");
        assertThat(claims.getIssuer()).isEqualTo("trustauth");
        
        assertThat(jwtService.extractUserId(claims)).isEqualTo(userId);
        assertThat(jwtService.extractUsername(claims)).isEqualTo("testuser");
    }

    @Test
    @DisplayName("Verify throws exception when signed with a different private key (tampered)")
    void verify_tamperedToken_throwsInvalidException() {
        UUID userId = UUID.randomUUID();
        
        // Sign with KeyPair 2
        String token = tamperedJwtService.sign(userId, "hacker", "ADMIN");
        
        // Attempt to verify with KeyPair 1
        assertThatThrownBy(() -> jwtService.verify(token))
                .isInstanceOf(TokenInvalidException.class)
                .hasMessageContaining("invalid or malformed");
    }

    @Test
    @DisplayName("Verify throws exception for garbage token format")
    void verify_garbageToken_throwsInvalidException() {
        assertThatThrownBy(() -> jwtService.verify("not.a.jwt"))
                .isInstanceOf(TokenInvalidException.class);
    }

    @Test
    @DisplayName("Verify throws TokenExpiredException for expired tokens")
    void verify_expiredToken_throwsExpiredException() {
        // Create properties with -1 TTL to create instantly expired tokens
        JwtProperties expiredProperties = new JwtProperties();
        expiredProperties.setIssuer("trustauth");
        expiredProperties.setAccessTokenTtlMinutes(-1); 
        expiredProperties.setPrivateKeyPath(privateKeyPath);
        expiredProperties.setPublicKeyPath(publicKeyPath);
        
        JwtService expiredJwtService = new JwtService(expiredProperties);
        expiredJwtService.init();

        String token = expiredJwtService.sign(UUID.randomUUID(), "testuser", "USER");

        assertThatThrownBy(() -> jwtService.verify(token))
                .isInstanceOf(TokenExpiredException.class)
                .hasMessageContaining("expired");
    }
}
