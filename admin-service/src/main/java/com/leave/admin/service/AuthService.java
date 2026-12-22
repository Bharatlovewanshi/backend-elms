
package com.leave.admin.service;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;

import com.leave.admin.dto.LoginRequest;
import com.leave.admin.dto.LoginResponse;
import com.leave.admin.entity.User;
import com.leave.admin.repository.UserRepository;
import com.leave.admin.security.JwtService;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserRepository userRepository;

    public AuthService(
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            UserRepository userRepository) {

        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    public LoginResponse login(LoginRequest request) {

        if (request == null
                || request.getUsername() == null
                || request.getUsername().isBlank()
                || request.getPassword() == null
                || request.getPassword().isBlank()) {

            throw new IllegalArgumentException(
                    "Username and password are required"
            );
        }

        String email = request.getUsername().trim();

        // Authenticate user credentials
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        email,
                        request.getPassword()
                )
        );

        // Fetch authenticated user
        User user = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new IllegalStateException(
                                "Authenticated user not found"
                        )
                );

        String role = user.getRole().name();

        // Generate JWT containing email, role and userId
        String token = jwtService.generateToken(
                user.getEmail(),
                role,
                user.getId()
        );

        return new LoginResponse(
                token,
                user.getId(),
                user.getEmail(),
                user.getEmail(),
                role
        );
    }
}
