package com.example.api_gateway.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Set<String> ALLOWED_ROLES = Set.of("CLIENT", "DRIVER");

    @Value("${security.jwt-secret:${JWT_SECRET:swift-local-dev-secret}}")
    private String jwtSecret;

    @Value("${security.token-ttl-minutes:180}")
    private long tokenTtlMinutes;

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, String> payload) {
        String username = payload != null ? payload.get("username") : null;
        String password = payload != null ? payload.get("password") : null;
        String role = payload != null ? payload.get("role") : null;

        if (username == null || username.isBlank() || password == null || password.isBlank() || role == null || role.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "username, password, and role are required"));
        }

        String normalizedRole = role.trim().toUpperCase();
        if (!ALLOWED_ROLES.contains(normalizedRole)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unsupported role"));
        }

        String token = createSignedToken(username.trim(), normalizedRole, jwtSecret, tokenTtlMinutes);
        Map<String, Object> response = new HashMap<>();
        response.put("token", token);
        response.put("role", normalizedRole);
        response.put("username", username.trim());
        return ResponseEntity.ok(response);
    }

    public static String createSignedToken(String username, String role, String secretKey, long ttlMinutes) {
        long expiryEpochMillis = System.currentTimeMillis() + (ttlMinutes * 60L * 1000L);
        String payload = username + "|" + role + "|" + expiryEpochMillis;
        String signature = sign(secretKey, payload);
        return base64UrlEncode(payload) + "." + signature;
    }

    public static TokenClaims validateToken(String token, String secretKey) {
        if (token == null || token.isBlank()) {
            return null;
        }

        String[] parts = token.split("\\.", 2);
        if (parts.length != 2) {
            return null;
        }

        String payloadBase64 = parts[0];
        String expectedSignature = parts[1];
        String payload = base64UrlDecode(payloadBase64);
        if (payload == null || payload.isBlank()) {
            return null;
        }

        String actualSignature = sign(secretKey, payload);
        if (!constantTimeEquals(expectedSignature, actualSignature)) {
            return null;
        }

        String[] fields = payload.split("\\|", 3);
        if (fields.length != 3) {
            return null;
        }

        String username = fields[0];
        String role = fields[1];
        long expiryEpochMillis;
        try {
            expiryEpochMillis = Long.parseLong(fields[2]);
        } catch (NumberFormatException e) {
            return null;
        }

        if (System.currentTimeMillis() > expiryEpochMillis) {
            return null;
        }

        return new TokenClaims(username, role, expiryEpochMillis);
    }

    private static String sign(String secretKey, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec keySpec = new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(keySpec);
            byte[] result = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(result);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to sign token", e);
        }
    }

    private static String base64UrlEncode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String base64UrlDecode(String value) {
        try {
            return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean constantTimeEquals(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        int diff = left.length() ^ right.length();
        for (int i = 0; i < Math.min(left.length(), right.length()); i++) {
            diff |= left.charAt(i) ^ right.charAt(i);
        }
        return diff == 0;
    }

    public record TokenClaims(String username, String role, long expiryEpochMillis) {
    }
}
