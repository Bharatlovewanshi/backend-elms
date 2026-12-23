
package com.leave.manager.security;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Filter responsible for authenticating incoming requests using JWT tokens.
 *
 * <p>Extracts the Bearer token from the Authorization header, validates
 * the token, retrieves user claims, and establishes authentication
 * in the Spring Security context.</p>
 *
 * <p>Requests without an Authorization header are allowed to continue
 * through the filter chain so that Spring Security can apply the
 * configured authorization rules.</p>
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /**
     * Logger used for authentication events and debugging information.
     */
    private static final Logger logger =
            LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    /**
     * Roles permitted by the application.
     */
    private static final Set<String> ALLOWED_ROLES =
            Set.of("MANAGER", "EMPLOYEE", "ADMIN");

    /**
     * Service responsible for JWT parsing and validation.
     */
    private final JwtService jwtService;

    /**
     * Creates the JWT authentication filter.
     *
     * @param jwtService service used to validate tokens and extract claims
     */
    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    /**
     * Processes each incoming request and establishes JWT authentication
     * when a valid Bearer token is provided.
     *
     * <p>Validates the Authorization header, verifies the JWT, extracts
     * the email, role, and user ID, and stores the authenticated user
     * in the Spring Security context.</p>
     *
     * @param request the incoming HTTP request
     * @param response the HTTP response
     * @param filterChain the remaining filter chain
     * @throws ServletException if servlet processing fails
     * @throws IOException if an input or output error occurs
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String requestUri = request.getRequestURI();

        String authorizationHeader =
                request.getHeader(HttpHeaders.AUTHORIZATION);

        logger.info(
                "Incoming request: method={}, URI={}, Authorization header present={}",
                request.getMethod(),
                requestUri,
                authorizationHeader != null
        );

        // Continue without JWT when the Authorization header is absent.
        if (authorizationHeader == null) {
            logger.warn(
                    "JWT missing for request: {}",
                    requestUri
            );

            filterChain.doFilter(request, response);
            return;
        }

        // Ensure that the Authorization header uses the Bearer scheme.
        if (!authorizationHeader.startsWith("Bearer ")) {
            logger.warn(
                    "Invalid Authorization header format for: {}",
                    requestUri
            );

            rejectRequest(
                    response,
                    "Invalid Authorization header"
            );
            return;
        }

        // Extract the token after removing the Bearer prefix.
        String token =
                authorizationHeader.substring(7).trim();

        if (token.isBlank()) {
            logger.warn("Empty JWT token received");

            rejectRequest(
                    response,
                    "Empty JWT token"
            );
            return;
        }

        try {

            logger.info("Starting JWT validation for {}", requestUri);

            // Verify the JWT signature, expiration, and required claims.
            boolean tokenValid =
                    jwtService.isTokenValid(token);

            logger.info(
                    "JWT validation result: {}",
                    tokenValid
            );

            if (!tokenValid) {
                logger.warn("JWT validation returned false");

                rejectRequest(
                        response,
                        "Invalid JWT claims"
                );
                return;
            }

            // Extract user information from the validated JWT.
            String email =
                    jwtService.extractEmail(token);

            String role =
                    jwtService.extractRole(token);

            Long userId =
                    jwtService.extractUserId(token);

            logger.info(
                    "JWT claims extracted successfully: email={}, role={}, userId={}",
                    email,
                    role,
                    userId
            );

            // Ensure that all required claims contain valid values.
            if (email == null || email.isBlank()
                    || role == null
                    || !ALLOWED_ROLES.contains(role)
                    || userId == null
                    || userId <= 0) {

                logger.warn(
                        "JWT claims are invalid: emailPresent={}, role={}, userId={}",
                        email != null && !email.isBlank(),
                        role,
                        userId
                );

                rejectRequest(
                        response,
                        "Invalid JWT claims"
                );
                return;
            }

            // Create authentication only when no authentication exists.
            if (SecurityContextHolder.getContext()
                    .getAuthentication() == null) {

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                email,
                                null,
                                List.of(
                                        new SimpleGrantedAuthority(
                                                "ROLE_" + role
                                        )
                                )
                        );

                // Store the authenticated user's ID for downstream services.
                authentication.setDetails(userId);

                // Register the authenticated user in Spring Security.
                SecurityContextHolder.getContext()
                        .setAuthentication(authentication);

                logger.info(
                        "Spring Security authentication created: email={}, role={}, userId={}",
                        email,
                        role,
                        userId
                );

            } else {

                logger.debug(
                        "SecurityContext already contains authentication"
                );
            }

        } catch (Exception exception) {

            // Reject the request if token parsing or validation fails.
            logger.error(
                    "JWT validation failed for request: {}. Exception type: {}, message: {}",
                    requestUri,
                    exception.getClass().getSimpleName(),
                    exception.getMessage(),
                    exception
            );

            rejectRequest(
                    response,
                    "Invalid or expired JWT token"
            );
            return;
        }

        // Continue processing through the remaining security filters.
        filterChain.doFilter(request, response);
    }

    /**
     * Rejects an unauthenticated request with an HTTP 401 response.
     *
     * <p>Clears the current SecurityContext before sending the error response.</p>
     *
     * @param response the HTTP response
     * @param message the reason for rejecting the request
     * @throws IOException if writing the response fails
     */
    private void rejectRequest(
            HttpServletResponse response,
            String message) throws IOException {

        logger.warn("Request rejected: {}", message);

        SecurityContextHolder.clearContext();

        response.sendError(
                HttpStatus.UNAUTHORIZED.value(),
                message
        );
    }

    /**
     * Determines whether the JWT filter should be skipped for a request.
     *
     * <p>The internal leave-event notification endpoint is excluded
     * because it uses its own internal secret-based authentication.</p>
     *
     * @param request the incoming HTTP request
     * @return {@code true} if JWT filtering should be skipped;
     *         otherwise, {@code false}
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "POST".equalsIgnoreCase(request.getMethod())
                && "/api/internal/notifications/leave-events"
                        .equals(request.getServletPath());
    }
}
