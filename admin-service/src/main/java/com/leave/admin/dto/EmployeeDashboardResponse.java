package com.leave.admin.dto;

public record EmployeeDashboardResponse(
        Long employeeId,
        String employeeName,
        String email,
        String designation,
        Long managerId
) {
}