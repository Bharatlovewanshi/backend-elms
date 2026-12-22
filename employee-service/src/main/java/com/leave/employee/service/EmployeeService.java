
package com.leave.employee.service;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.leave.employee.entity.AdminEmployee;
import com.leave.employee.repository.AdminEmployeeRepository;

@Service
@Transactional
public class EmployeeService {

    private final AdminEmployeeRepository adminEmployeeRepository;

    public EmployeeService(AdminEmployeeRepository adminEmployeeRepository) {
        this.adminEmployeeRepository = adminEmployeeRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getEmployeeResponseByEmail(String email) {

        AdminEmployee employee = getEmployeeByEmail(email);

        return convertToResponse(employee);
    }

    public Map<String, Object> updateMyProfile(
            String email, Map<String, Object> request) {

        AdminEmployee employee = getEmployeeByEmail(email);

        String employeeName = request.get("employeeName") == null
                ? employee.getEmployeeName()
                : request.get("employeeName").toString().trim();

        String designation = request.get("designation") == null
                ? employee.getDesignation()
                : request.get("designation").toString().trim();

        if (employeeName == null || employeeName.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Employee name cannot be empty");
        }

        if (designation == null || designation.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Designation cannot be empty");
        }

        employee.setEmployeeName(employeeName);
        employee.setDesignation(designation);

        AdminEmployee updatedEmployee =
                adminEmployeeRepository.save(employee);

        return convertToResponse(updatedEmployee);
    }

    private AdminEmployee getEmployeeByEmail(String email) {

        return adminEmployeeRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Employee profile not found"));
    }

    private Map<String, Object> convertToResponse(AdminEmployee employee) {

        Map<String, Object> response = new LinkedHashMap<>();

        response.put("employeeId", employee.getEmployeeId());
        response.put("employeeName", employee.getEmployeeName());
        response.put("email", employee.getEmail());
        response.put("designation", employee.getDesignation());
        response.put("managerId", employee.getManagerId());
        response.put("userId", employee.getUser().getId());

        return response;
    }
}
