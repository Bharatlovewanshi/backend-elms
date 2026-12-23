
package com.leave.admin.service.impl;

import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leave.admin.dto.EmployeeRequest;
import com.leave.admin.dto.EmployeeResponse;
import com.leave.admin.dto.ManagerAssignmentRequest;
import com.leave.admin.dto.ManagerResponse;
import com.leave.admin.entity.AuditLog;
import com.leave.admin.entity.Employee;
import com.leave.admin.entity.EmployeeDirectory;
import com.leave.admin.entity.Manager;
import com.leave.admin.entity.User;
import com.leave.admin.enums.AuditAction;
import com.leave.admin.enums.UserRole;
import com.leave.admin.exception.AdminOperationException;
import com.leave.admin.repository.EmployeeDirectoryRepository;
import com.leave.admin.repository.EmployeeRepository;
import com.leave.admin.repository.ManagerRepository;
import com.leave.admin.repository.UserRepository;
import com.leave.admin.service.AuditLogService;
import com.leave.admin.service.EmployeeManagementService;

@Service
@Transactional
public class EmployeeManagementServiceImpl
        implements EmployeeManagementService {

    private final EmployeeRepository employeeRepository;
    private final ManagerRepository managerRepository;
    private final AuditLogService auditLogService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmployeeDirectoryRepository employeeDirectoryRepository;

    public EmployeeManagementServiceImpl(
            EmployeeRepository employeeRepository,
            ManagerRepository managerRepository,
            AuditLogService auditLogService,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            EmployeeDirectoryRepository employeeDirectoryRepository) {

        this.employeeRepository = employeeRepository;
        this.managerRepository = managerRepository;
        this.auditLogService = auditLogService;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.employeeDirectoryRepository = employeeDirectoryRepository;
    }

    // CREATE EMPLOYEE
@Override
public EmployeeResponse createEmployee(EmployeeRequest request) {

    if (userRepository.existsByEmail(request.getEmail())) {
        throw new RuntimeException("Email already exists");
    }

    // 1. Create user account
    User user = new User();
    user.setEmail(request.getEmail());
    user.setPassword(passwordEncoder.encode(request.getPassword()));
    user.setRole(UserRole.EMPLOYEE);
    user.setEnabled(true);

    User savedUser = userRepository.save(user);

    // 2. Create employee record in admin_employees
    Employee employee = new Employee();
    employee.setEmployeeName(request.getEmployeeName());
    employee.setEmail(request.getEmail());
    employee.setDesignation(request.getDesignation());
    employee.setUser(savedUser);

    Employee savedEmployee = employeeRepository.save(employee);

    // 3. Create employee record in employees table
    String[] nameParts = request.getEmployeeName().trim().split("\\s+", 2);

    EmployeeDirectory employeeDirectory = new EmployeeDirectory();

    employeeDirectory.setFirstName(nameParts[0]);
    employeeDirectory.setLastName(
        nameParts.length > 1 ? nameParts[1] : ""
    );

    employeeDirectory.setEmail(request.getEmail());

    // Generate unique employee code using saved user ID
    employeeDirectory.setEmployeeCode(
        "EMP" + String.format("%05d", savedUser.getId())
    );

    employeeDirectory.setDesignation(request.getDesignation());

    // These fields are nullable in employees table
    employeeDirectory.setDepartment(null);
    employeeDirectory.setManagerId(null);

    employeeDirectory.setUserId(savedUser.getId());

    employeeDirectoryRepository.save(employeeDirectory);

    // 4. Create audit log
    createEmployeeAuditLog(
        savedEmployee.getEmployeeId(),
        AuditAction.CREATE,
        null,
        savedEmployee.getEmployeeName()
    );

    return convertToResponse(savedEmployee);
}

    // GET ALL EMPLOYEES
    @Override
    @Transactional(readOnly = true)
    public List<EmployeeResponse> getAllEmployees() {

        return employeeRepository.findAll()
                .stream()
                .map(this::convertToResponse)
                .toList();
    }

    // GET EMPLOYEE BY ID
    @Override
    @Transactional(readOnly = true)
    public EmployeeResponse getEmployeeById(Long employeeId) {

        Employee employee = findEmployee(employeeId);

        return convertToResponse(employee);
    }

    // UPDATE EMPLOYEE
    @Override
    public EmployeeResponse updateEmployee(
            Long employeeId,
            EmployeeRequest request) {

        Employee employee = findEmployee(employeeId);

        String newEmail = request.getEmail();

        // Check whether the new email belongs to another account
        User linkedUser = employee.getUser();

        if (userRepository.existsByEmail(newEmail)
                && !linkedUser.getEmail().equalsIgnoreCase(newEmail)) {

            throw new AdminOperationException(
                    "Email already belongs to another account: "
                            + newEmail);
        }

        String oldValue = employee.getEmployeeName();

        // Update linked login account email
        linkedUser.setEmail(newEmail);
        userRepository.save(linkedUser);

        // Update employee profile
        employee.setEmployeeName(request.getEmployeeName());
        employee.setEmail(newEmail);
        employee.setDesignation(request.getDesignation());

        Employee updatedEmployee = employeeRepository.save(employee);

        createEmployeeAuditLog(
                updatedEmployee.getEmployeeId(),
                AuditAction.UPDATE,
                oldValue,
                updatedEmployee.getEmployeeName());

        return convertToResponse(updatedEmployee);
    }

    // DELETE EMPLOYEE
    @Override
    public void deleteEmployee(Long employeeId) {

        Employee employee = findEmployee(employeeId);

        User user = employee.getUser();

        createEmployeeAuditLog(
                employee.getEmployeeId(),
                AuditAction.DELETE,
                employee.getEmployeeName(),
                null);

        // Delete profile and associated login account
        employeeRepository.delete(employee);

        if (user != null) {
            userRepository.delete(user);
        }
    }

    // ASSIGN OR REASSIGN MANAGER

// ASSIGN OR REASSIGN MANAGER
@Override
public EmployeeResponse assignManager(
        Long employeeId,
        ManagerAssignmentRequest request) {

    // 1. Find employee in admin_employees
    Employee employee = findEmployee(employeeId);

    // 2. Find manager profile in admin_managers
    Long managerId = request.getManagerId();

    Manager manager = managerRepository.findById(managerId)
            .orElseThrow(() -> new AdminOperationException(
                    "Manager not found with ID: " + managerId));

    // 3. Get manager's linked users.id
    Long managerUserId = manager.getUser().getId();

    // 4. Store old manager ID for audit log
    Long oldManagerId = employee.getManagerId();

    // 5. Update admin_employees.manager_id
    employee.setManagerId(manager.getManagerId());

    Employee updatedEmployee = employeeRepository.save(employee);

    // 6. Find corresponding employee in employees table
    Long employeeUserId = employee.getUser().getId();

    EmployeeDirectory employeeDirectory =
            employeeDirectoryRepository.findByUserId(employeeUserId)
                    .orElse(null);

    // 7. Update employees.manager_id using users.id
    // Historical employees without a directory record are skipped.
    if (employeeDirectory != null) {

        employeeDirectory.setManagerId(managerUserId);

        employeeDirectoryRepository.save(employeeDirectory);
    }

    // 8. Create audit log
    AuditLog auditLog = new AuditLog();

    auditLog.setAdminUserId(1L);
    auditLog.setAction(AuditAction.UPDATE);
    auditLog.setEntityType("EMPLOYEE");
    auditLog.setEntityReference(employeeId);

    auditLog.setOldValue(
            oldManagerId == null ? null : oldManagerId.toString());

    auditLog.setNewValue(manager.getManagerId().toString());

    auditLog.setReason(
            oldManagerId == null
                    ? "Manager assigned to employee by admin"
                    : "Employee manager reassigned by admin");

    auditLogService.createAuditLog(auditLog);

    return convertToResponse(updatedEmployee);
}


    // GET MANAGER ASSIGNED TO AN EMPLOYEE
    @Override
    @Transactional(readOnly = true)
    public ManagerResponse getAssignedManager(Long employeeId) {

        Employee employee = findEmployee(employeeId);

        Long managerId = employee.getManagerId();

        if (managerId == null) {
            throw new AdminOperationException(
                    "No manager assigned to employee ID: " + employeeId);
        }

        Manager manager = managerRepository.findById(managerId)
                .orElseThrow(() -> new AdminOperationException(
                        "Manager not found with ID: " + managerId));

        return convertManagerToResponse(manager);
    }

    // GET ALL EMPLOYEES UNDER A MANAGER
    @Override
    @Transactional(readOnly = true)
    public List<EmployeeResponse> getEmployeesByManager(Long managerId) {

        managerRepository.findById(managerId)
                .orElseThrow(() -> new AdminOperationException(
                        "Manager not found with ID: " + managerId));

        return employeeRepository.findByManagerId(managerId)
                .stream()
                .map(this::convertToResponse)
                .toList();
    }

    // FIND EMPLOYEE
    private Employee findEmployee(Long employeeId) {

        return employeeRepository.findById(employeeId)
                .orElseThrow(() -> new AdminOperationException(
                        "Employee not found with ID: " + employeeId));
    }

    // CONVERT EMPLOYEE ENTITY TO RESPONSE DTO
    private EmployeeResponse convertToResponse(Employee employee) {

        return new EmployeeResponse(
                employee.getEmployeeId(),
                employee.getEmployeeName(),
                employee.getEmail(),
                employee.getDesignation(),
                employee.getManagerId());
    }

    // CONVERT MANAGER ENTITY TO RESPONSE DTO
    private ManagerResponse convertManagerToResponse(Manager manager) {

        return new ManagerResponse(
                manager.getManagerId(),
                manager.getManagerName(),
                manager.getEmail(),
                manager.getDesignation());
    }

    // CREATE EMPLOYEE AUDIT LOG
    private void createEmployeeAuditLog(
            Long employeeId,
            AuditAction action,
            String oldValue,
            String newValue) {

        AuditLog auditLog = new AuditLog();

        // Temporary admin ID; replace with authenticated admin identity.
        auditLog.setAdminUserId(1L);
        auditLog.setAction(action);
        auditLog.setEntityType("EMPLOYEE");
        auditLog.setEntityReference(employeeId);
        auditLog.setOldValue(oldValue);
        auditLog.setNewValue(newValue);
        auditLog.setReason(
                "Employee " + action.name().toLowerCase()
                        + " by admin");

        auditLogService.createAuditLog(auditLog);
    }
}
