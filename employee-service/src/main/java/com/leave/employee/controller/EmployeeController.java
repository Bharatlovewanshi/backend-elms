
package com.leave.employee.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import com.leave.employee.service.EmployeeService;

@RestController
@RequestMapping("/api/employees")
public class EmployeeController {

    private final EmployeeService employeeService;

    public EmployeeController(EmployeeService employeeService) {
        this.employeeService = employeeService;
    }

    // Get logged-in employee profile
    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> getMyProfile(
            Authentication authentication) {

        String email = authentication.getName();

        return ResponseEntity.ok(
                employeeService.getEmployeeResponseByEmail(email));
    }

    // Update logged-in employee profile
    @PutMapping("/me")
    public ResponseEntity<Map<String, Object>> updateMyProfile(
            Authentication authentication,
            @RequestBody Map<String, Object> request) {

        String email = authentication.getName();

        return ResponseEntity.ok(
                employeeService.updateMyProfile(email, request));
    }
}
