
package com.leave.admin.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leave.admin.dto.AdminDashboardResponse;
import com.leave.admin.dto.EmployeeDashboardResponse;
import com.leave.admin.dto.EmployeeResponse;
import com.leave.admin.service.AdminDashboardService;
import com.leave.admin.service.AdminService;

@RestController
@RequestMapping("/api/admin/dashboard")
public class AdminDashboardController {

    private final AdminDashboardService adminDashboardService;
    private final AdminService adminService;

    public AdminDashboardController(
            AdminDashboardService adminDashboardService,
            AdminService adminService) {

        this.adminDashboardService = adminDashboardService;
        this.adminService = adminService;
    }

    // Dashboard summary
    @GetMapping
    public ResponseEntity<AdminDashboardResponse> getDashboardSummary() {

        return ResponseEntity.ok(
                adminDashboardService.getDashboardSummary()
        );
    }

    // Get employees from admin_employees table
    @GetMapping("/employees")
    public ResponseEntity<List<EmployeeDashboardResponse>>
            getDashboardEmployees() {

        List<EmployeeDashboardResponse> employees =
                adminService.getAllEmployees()
                        .stream()
                        .map(employee -> new EmployeeDashboardResponse(
                                employee.getEmployeeId(),
                                employee.getEmployeeName(),
                                employee.getEmail(),
                                employee.getDesignation(),
                                employee.getManagerId()
                        ))
                        .toList();

        return ResponseEntity.ok(employees);
    }
}
