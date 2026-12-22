
package com.leave.admin.config;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.leave.admin.entity.User;
import com.leave.admin.enums.UserRole;
import com.leave.admin.repository.UserRepository;

@Configuration
public class AdminUserInitializer {

    @Bean
    CommandLineRunner createInitialAdmin(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        return args -> {

            // Read environment variables
            String email = System.getenv("ADMIN_EMAIL");
            String password = System.getenv("ADMIN_PASSWORD");

            // Check environment variables
            if (email == null || email.isBlank()
                    || password == null || password.isBlank()) {

                System.out.println(
                    "Admin environment variables not configured.");
                return;
            }

            // Check whether admin already exists
            if (userRepository.existsByEmail(email)) {

                System.out.println("Admin account already exists.");
                return;
            }

            // Create admin account
            User admin = new User();

            admin.setEmail(email);
            admin.setPassword(passwordEncoder.encode(password));
            admin.setRole(UserRole.ADMIN);
            admin.setEnabled(true);

            userRepository.save(admin);

            System.out.println(
                "Initial admin account created successfully.");
        };
    }
}
