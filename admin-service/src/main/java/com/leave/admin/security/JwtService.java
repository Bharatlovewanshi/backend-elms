
package com.leave.admin.security;

import java.security.MessageDigest;
import java.util.Date;
import java.util.HexFormat;

import javax.crypto.SecretKey;

import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

@Service
public class JwtService {

    @Value("${jwt.secret}")
    private String secretKey;

    private static final long EXPIRATION_TIME =
            1000L * 60 * 60; // 1 hour

    /**
     * Generate signing key from Base64 encoded secret.
     */
    private SecretKey getSigningKey() {

        byte[] keyBytes = Decoders.BASE64.decode(secretKey);

        return Keys.hmacShaKeyFor(keyBytes);
    }

    /**
     * Generate JWT with username, role and userId.
     * This should be used for Admin login.
     */
    public String generateToken(
            String username,
            String role,
            Long userId) {

        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException(
                    "Username cannot be empty"
            );
        }

        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException(
                    "Role cannot be empty"
            );
        }

        if (userId == null) {
            throw new IllegalArgumentException(
                    "User ID cannot be null"
            );
        }

        Date issuedAt = new Date();

        Date expiration = new Date(
                issuedAt.getTime() + EXPIRATION_TIME
        );

        return Jwts.builder()
                .subject(username)
                .claim("role", role)
                .claim("userId", userId)
                .issuedAt(issuedAt)
                .expiration(expiration)
                .signWith(getSigningKey())
                .compact();
    }

    /**
     * Generate JWT with username only.
     *
     * Use only for endpoints that do not require
     * role or userId claims.
     */
    public String generateToken(String username) {

        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException(
                    "Username cannot be empty"
            );
        }

        Date issuedAt = new Date();

        Date expiration = new Date(
                issuedAt.getTime() + EXPIRATION_TIME
        );

        return Jwts.builder()
                .subject(username)
                .issuedAt(issuedAt)
                .expiration(expiration)
                .signWith(getSigningKey())
                .compact();
    }

    /**
     * Extract username/email from JWT.
     */
    public String extractUsername(String token) {

        return extractAllClaims(token).getSubject();
    }

    /**
     * Extract role from JWT.
     */
    public String extractRole(String token) {

        return extractAllClaims(token)
                .get("role", String.class);
    }

    /**
     * Extract userId from JWT.
     */
    public Long extractUserId(String token) {

        return extractAllClaims(token)
                .get("userId", Long.class);
    }

    /**
     * Validate JWT against username.
     */
    public boolean isTokenValid(
            String token,
            String username) {

        try {

            Claims claims = extractAllClaims(token);

            String extractedUsername = claims.getSubject();

            Date expiration = claims.getExpiration();

            return extractedUsername != null
                    && extractedUsername.equals(username)
                    && expiration != null
                    && expiration.after(new Date());

        } catch (Exception exception) {

            return false;
        }
    }

    /**
     * Validate JWT including role and userId.
     */
    public boolean isTokenValid(
            String token,
            String username,
            String role,
            Long userId) {

        try {

            Claims claims = extractAllClaims(token);

            return isTokenValid(token, username)
                    && role.equals(claims.get("role", String.class))
                    && userId.equals(claims.get("userId", Long.class));

        } catch (Exception exception) {

            return false;
        }
    }

    /**
     * Extract all JWT claims after signature verification.
     */
    private Claims extractAllClaims(String token) {

        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Verify JWT secret configuration at startup.
     * Only the fingerprint is logged, never the secret.
     */
    @PostConstruct
    public void checkJwtSecret() {

        try {

            byte[] keyBytes = Decoders.BASE64.decode(secretKey);

            // Validate key length and algorithm compatibility.
            Keys.hmacShaKeyFor(keyBytes);

            byte[] hash = MessageDigest
                    .getInstance("SHA-256")
                    .digest(keyBytes);

            String fingerprint = HexFormat.of()
                    .formatHex(hash)
                    .substring(0, 16);

            System.out.println(
                    "JWT SECRET FINGERPRINT: " + fingerprint
            );

        } catch (Exception exception) {

            throw new IllegalStateException(
                    "Invalid JWT secret configuration. "
                    + "Check Base64 encoding and key length.",
                    exception
            );
        }
    }
}
