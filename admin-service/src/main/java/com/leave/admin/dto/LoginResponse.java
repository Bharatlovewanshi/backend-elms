
package com.leave.admin.dto;

public class LoginResponse {

    private final String token;
    private final String tokenType;
    private final Long id;
    private final String username;
    private final String email;
    private final String role;

    public LoginResponse(
            String token,
            Long id,
            String username,
            String email,
            String role) {

        this.token = token;
        this.tokenType = "Bearer";
        this.id = id;
        this.username = username;
        this.email = email;
        this.role = role;
    }

    public String getToken() {
        return token;
    }

    public String getTokenType() {
        return tokenType;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public String getRole() {
        return role;
    }
}
