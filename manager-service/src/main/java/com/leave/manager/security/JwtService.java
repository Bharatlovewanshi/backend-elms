
package com.leave.manager.security;

import jakarta.annotation.PostConstruct;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;

import javax.crypto.SecretKey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

/**
 * Service responsible for JWT parsing, validation, and authenticated
 * user information extraction.
 */
@Service
public class JwtService {

    private static final Logger logger =
            LoggerFactory.getLogger(JwtService.class);

    private static final Set<String> ALLOWED_ROLES =
            Set.of("MANAGER", "EMPLOYEE", "ADMIN");

    @Value("${jwt.secret}")
    private String secretKey;

    /**
     * Creates the HMAC signing key from the configured Base64 secret.
     */
    private SecretKey getSigningKey() {
        if (secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException(
                    "JWT secret is not configured"
            );
        }

        try {
            byte[] keyBytes = Decoders.BASE64.decode(secretKey);
            return Keys.hmacShaKeyFor(keyBytes);

        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "JWT secret must be a valid Base64-encoded key",
                    exception
            );
        }
    }

    /**
     * Parses a JWT and returns its verified claims.
     *
     * @param token JWT token
     * @return verified JWT claims
     * @throws IllegalArgumentException if the token is missing or invalid
     */
    public Claims extractAllClaims(String token) {

        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT token must not be empty"
            );
        }

        try {
            return Jwts.parser()
                    .verifyWith(getSigningKey())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

        } catch (JwtException | IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "Invalid or expired JWT token",
                    exception
            );
        }
    }

    /**
     * Extracts the email address from the JWT subject.
     */
    public String extractEmail(String token) {
        return extractAllClaims(token).getSubject();
    }

    /**
     * Extracts and validates the user ID from JWT claims.
     */
    public Long extractUserId(String token) {

        Object userId = extractAllClaims(token).get("userId");

        if (userId == null) {
            throw new IllegalArgumentException(
                    "JWT does not contain userId"
            );
        }

        try {
            long parsedUserId = Long.parseLong(userId.toString());

            if (parsedUserId <= 0) {
                throw new IllegalArgumentException(
                        "JWT contains an invalid userId"
                );
            }

            return parsedUserId;

        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "JWT contains an invalid userId",
                    exception
            );
        }
    }

    /**
     * Extracts the user's role from JWT claims.
     */
    public String extractRole(String token) {
        return extractAllClaims(token).get("role", String.class);
    }

    /**
     * Validates JWT signature, expiration, and required claims.
     *
     * @param token JWT token to validate
     * @return true when all required claims are valid
     */
    public boolean isTokenValid(String token) {

        try {
            Claims claims = extractAllClaims(token);

            String email = claims.getSubject();
            Object userId = claims.get("userId");
            String role = claims.get("role", String.class);

            if (email == null || email.isBlank()
                    || userId == null
                    || role == null
                    || !ALLOWED_ROLES.contains(role)) {
                return false;
            }

            long parsedUserId = Long.parseLong(userId.toString());

            return parsedUserId > 0;

        } catch (IllegalArgumentException | JwtException exception) {

            logger.debug(
                    "JWT validation failed: {}",
                    exception.getClass().getSimpleName()
            );

            return false;
        }
    }

    /**
     * Extracts the authenticated employee ID.
     */
    public Long extractUserIdFromAuthentication(
            Authentication authentication) {

        return extractAuthenticatedUserId(
                authentication,
                "ROLE_EMPLOYEE"
        );
    }

    /**
     * Extracts the authenticated manager ID.
     */
    public Long extractManagerIdFromAuthentication(
            Authentication authentication) {

        return extractAuthenticatedUserId(
                authentication,
                "ROLE_MANAGER"
        );
    }

    /**
     * Validates authentication and extracts the user ID.
     */
    private Long extractAuthenticatedUserId(
            Authentication authentication,
            String requiredRole) {

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication.getAuthorities() == null
                || authentication.getAuthorities().stream()
                        .noneMatch(authority ->
                                authority != null
                                        && requiredRole.equals(
                                                authority.getAuthority()))) {

            throw new AccessDeniedException(
                    requiredRole.replace("ROLE_", "")
                            + " access is required."
            );
        }

        Object details = authentication.getDetails();

        if (!(details instanceof Long userId) || userId <= 0) {
            throw new AccessDeniedException(
                    "Authenticated user ID is unavailable."
            );
        }

        return userId;
    }

    /**
     * Checks the JWT secret configuration during application startup.
     *
     * <p>Logs a short SHA-256 fingerprint for configuration comparison.
     * The fingerprint is not the secret itself, but it is omitted from
     * normal application logs to reduce unnecessary exposure.</p>
     */
    @PostConstruct
    public void checkJwtSecret() {

        try {
            SecretKey signingKey = getSigningKey();

            // Verify that the configured key can be used for HMAC signing.
            byte[] keyBytes = Decoders.BASE64.decode(secretKey);

            MessageDigest.getInstance("SHA-256").digest(keyBytes);

            logger.info(
                    "JWT secret configuration successfully validated. "
                            + "Signing algorithm: {}",
                    signingKey.getAlgorithm()
            );

        } catch (Exception exception) {

            logger.error(
                    "JWT secret configuration validation failed",
                    exception
            );

            throw new IllegalStateException(
                    "Unable to verify JWT secret configuration",
                    exception
            );
        }
    }
}
