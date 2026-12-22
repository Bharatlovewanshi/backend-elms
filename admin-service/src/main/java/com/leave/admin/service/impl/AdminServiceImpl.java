
package com.leave.admin.service.impl;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leave.admin.dto.EmployeeResponse;
import com.leave.admin.dto.LeaveRecordResponse;
import com.leave.admin.entity.AuditLog;
import com.leave.admin.enums.AuditAction;
import com.leave.admin.exception.AdminOperationException;
import com.leave.admin.repository.EmployeeRepository;
import com.leave.admin.service.AdminService;
import com.leave.admin.service.AuditLogService;

@Service
public class AdminServiceImpl implements AdminService {

    @PersistenceContext
    private EntityManager entityManager;

    private final AuditLogService auditLogService;
    private final EmployeeRepository employeeRepository;

    public AdminServiceImpl(
            AuditLogService auditLogService,
            EmployeeRepository employeeRepository) {

        this.auditLogService = auditLogService;
        this.employeeRepository = employeeRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<EmployeeResponse> getAllEmployees() {

        return employeeRepository.findAll()
                .stream()
                .map(employee -> new EmployeeResponse(
                        employee.getEmployeeId(),
                        employee.getEmployeeName(),
                        employee.getEmail(),
                        employee.getDesignation(),
                        employee.getManagerId()
                ))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public EmployeeResponse getEmployeeById(Long employeeId) {

        return employeeRepository.findById(employeeId)
                .map(employee -> new EmployeeResponse(
                        employee.getEmployeeId(),
                        employee.getEmployeeName(),
                        employee.getEmail(),
                        employee.getDesignation(),
                        employee.getManagerId()
                ))
                .orElseThrow(() -> new AdminOperationException(
                        "Employee not found with ID: " + employeeId
                ));
    }

    // Retrieve all actual leave applications
    @Override
    @Transactional(readOnly = true)
    public List<LeaveRecordResponse> getAllLeaveRequests() {

        String sql = """
                SELECT
                    la.id,
                    la.employee_id,
                    ae.employee_name,
                    la.leave_type,
                    la.start_date,
                    la.end_date,
                    la.reason,
                    la.status
                FROM leave_applications la
                LEFT JOIN admin_employees ae
                    ON ae.employee_id = la.employee_id
                ORDER BY la.applied_at DESC, la.id DESC
                """;

        return entityManager.createNativeQuery(sql)
                .getResultList()
                .stream()
                .map(row -> mapLeaveRecord((Object[]) row))
                .toList();
    }

    // Retrieve actual leave applications by status
    @Override
    @Transactional(readOnly = true)
    public List<LeaveRecordResponse> getLeaveRequestsByStatus(
            String status) {

        if (status == null || status.isBlank()) {
            throw new AdminOperationException(
                    "Leave status is required"
            );
        }

        String sql = """
                SELECT
                    la.id,
                    la.employee_id,
                    ae.employee_name,
                    la.leave_type,
                    la.start_date,
                    la.end_date,
                    la.reason,
                    la.status
                FROM leave_applications la
                LEFT JOIN admin_employees ae
                    ON ae.employee_id = la.employee_id
                WHERE la.status = :status
                ORDER BY la.applied_at DESC, la.id DESC
                """;

        return entityManager.createNativeQuery(sql)
                .setParameter("status", status.trim().toUpperCase())
                .getResultList()
                .stream()
                .map(row -> mapLeaveRecord((Object[]) row))
                .toList();
    }

    // Retrieve actual leave applications by employee ID
    @Override
    @Transactional(readOnly = true)
    public List<LeaveRecordResponse> getLeaveRequestsByEmployeeId(
            Long employeeId) {

        if (employeeId == null) {
            throw new AdminOperationException(
                    "Employee ID is required"
            );
        }

        String sql = """
                SELECT
                    la.id,
                    la.employee_id,
                    ae.employee_name,
                    la.leave_type,
                    la.start_date,
                    la.end_date,
                    la.reason,
                    la.status
                FROM leave_applications la
                LEFT JOIN admin_employees ae
                    ON ae.employee_id = la.employee_id
                WHERE la.employee_id = :employeeId
                ORDER BY la.applied_at DESC, la.id DESC
                """;

        return entityManager.createNativeQuery(sql)
                .setParameter("employeeId", employeeId)
                .getResultList()
                .stream()
                .map(row -> mapLeaveRecord((Object[]) row))
                .toList();
    }

    // Retrieve leave application by actual database ID
    @Override
    @Transactional(readOnly = true)
    public LeaveRecordResponse getLeaveRequestById(Long leaveId) {

        String sql = """
                SELECT
                    la.id,
                    la.employee_id,
                    ae.employee_name,
                    la.leave_type,
                    la.start_date,
                    la.end_date,
                    la.reason,
                    la.status
                FROM leave_applications la
                LEFT JOIN admin_employees ae
                    ON ae.employee_id = la.employee_id
                WHERE la.id = :leaveId
                """;

        List<?> results = entityManager.createNativeQuery(sql)
                .setParameter("leaveId", leaveId)
                .getResultList();

        if (results.isEmpty()) {
            throw new AdminOperationException(
                    "Leave request not found with ID: " + leaveId
            );
        }

        return mapLeaveRecord((Object[]) results.get(0));
    }

    // Approve pending leave application
    @Override
    @Transactional
    public LeaveRecordResponse approveLeaveRequest(
            Long leaveId,
            Long adminUserId) {

        LeaveRecordResponse leave = getLeaveRequestById(leaveId);

        if (!"PENDING".equalsIgnoreCase(leave.getStatus())) {
            throw new AdminOperationException(
                    "Only pending leave requests can be approved"
            );
        }

        int updated = entityManager.createNativeQuery("""
                UPDATE leave_applications
                SET status = 'APPROVED',
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE id = :leaveId
                  AND status = 'PENDING'
                """)
                .setParameter("leaveId", leaveId)
                .executeUpdate();

        if (updated == 0) {
            throw new AdminOperationException(
                    "Leave request is no longer pending"
            );
        }

        AuditLog auditLog = new AuditLog();
        auditLog.setAdminUserId(adminUserId);
        auditLog.setAction(AuditAction.UPDATE);
        auditLog.setEntityType("LEAVE");
        auditLog.setEntityReference(leaveId);
        auditLog.setOldValue("PENDING");
        auditLog.setNewValue("APPROVED");
        auditLog.setReason("Leave approved by admin");

        auditLogService.createAuditLog(auditLog);

        return getLeaveRequestById(leaveId);
    }

    // Reject pending leave application
    @Override
    @Transactional
    public LeaveRecordResponse rejectLeaveRequest(
            Long leaveId,
            Long adminUserId,
            String reason) {

        if (reason == null || reason.isBlank()) {
            throw new AdminOperationException(
                    "Rejection reason is required"
            );
        }

        LeaveRecordResponse leave = getLeaveRequestById(leaveId);

        if (!"PENDING".equalsIgnoreCase(leave.getStatus())) {
            throw new AdminOperationException(
                    "Only pending leave requests can be rejected"
            );
        }

        int updated = entityManager.createNativeQuery("""
                UPDATE leave_applications
                SET status = 'REJECTED',
                    reason = :reason,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE id = :leaveId
                  AND status = 'PENDING'
                """)
                .setParameter("reason", reason.trim())
                .setParameter("leaveId", leaveId)
                .executeUpdate();

        if (updated == 0) {
            throw new AdminOperationException(
                    "Leave request is no longer pending"
            );
        }

        AuditLog auditLog = new AuditLog();
        auditLog.setAdminUserId(adminUserId);
        auditLog.setAction(AuditAction.UPDATE);
        auditLog.setEntityType("LEAVE");
        auditLog.setEntityReference(leaveId);
        auditLog.setOldValue("PENDING");
        auditLog.setNewValue("REJECTED");
        auditLog.setReason(reason.trim());

        auditLogService.createAuditLog(auditLog);

        return getLeaveRequestById(leaveId);
    }

    // Convert database row into existing response DTO
    private LeaveRecordResponse mapLeaveRecord(Object[] row) {

        Long leaveId = ((Number) row[0]).longValue();
        Long employeeId = ((Number) row[1]).longValue();

        String employeeName = row[2] != null
                ? row[2].toString()
                : "Unknown Employee";

        String leaveType = row[3] != null
                ? row[3].toString()
                : "";

        LocalDate startDate = toLocalDate(row[4]);
        LocalDate endDate = toLocalDate(row[5]);

        String reason = row[6] != null
                ? row[6].toString()
                : "";

        String status = row[7] != null
                ? row[7].toString()
                : "";

        return new LeaveRecordResponse(
                leaveId,
                employeeId,
                employeeName,
                leaveType,
                startDate,
                endDate,
                reason,
                status
        );
    }

    private LocalDate toLocalDate(Object value) {

        if (value instanceof Date date) {
            return date.toLocalDate();
        }

        if (value instanceof LocalDate localDate) {
            return localDate;
        }

        return value != null
                ? LocalDate.parse(value.toString())
                : null;
    }
}
