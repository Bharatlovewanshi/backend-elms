
package com.leave.employee.security;

import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.leave.employee.entity.User;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

@Service
public class JwtService {

    @Value("${jwt.secret}")
    private String secretKey;

    // Extract email from Admin-issued JWT
    public String extractEmail(String token) {
        return extractAllClaims(token).getSubject();
    }

    // Extract user ID from JWT
    public Long extractUserId(String token) {
        return extractAllClaims(token).get("userId", Long.class);
    }

    // Extract role from JWT
    public String extractRole(String token) {
        return extractAllClaims(token).get("role", String.class);
    }

    // Validate token against the authenticated user
    public boolean isTokenValid(String token, User user) {

        Claims claims = extractAllClaims(token);

        String email = claims.getSubject();
        Date expiration = claims.getExpiration();

        return email != null
                && email.equals(user.getEmail())
                && expiration != null
                && expiration.after(new Date());
    }

    // Extract all claims after verifying the signature
    private Claims extractAllClaims(String token) {

        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    // Convert Base64 secret into signing key
    private SecretKey getSigningKey() {

        byte[] keyBytes = Decoders.BASE64.decode(secretKey);

        return Keys.hmacShaKeyFor(keyBytes);
    }
}
