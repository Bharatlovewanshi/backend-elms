
package com.leave.employee.service;

import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.leave.employee.dto.response.ManagerEmployeeResponse;
import com.leave.employee.dto.response.ManagerLeaveResponse;
import com.leave.employee.entity.AdminEmployee;
import com.leave.employee.entity.AdminManager;
import com.leave.employee.entity.LeaveApplication;
import com.leave.employee.enums.LeaveStatus;
import com.leave.employee.repository.AdminEmployeeRepository;
import com.leave.employee.repository.AdminManagerRepository;
import com.leave.employee.repository.LeaveRepository;

@Service
@Transactional
public class ManagerLeaveService {

    private final AdminManagerRepository adminManagerRepository;
    private final AdminEmployeeRepository adminEmployeeRepository;
    private final LeaveRepository leaveRepository;

    public ManagerLeaveService(
            AdminManagerRepository adminManagerRepository,
            AdminEmployeeRepository adminEmployeeRepository,
            LeaveRepository leaveRepository) {

        this.adminManagerRepository = adminManagerRepository;
        this.adminEmployeeRepository = adminEmployeeRepository;
        this.leaveRepository = leaveRepository;
    }

    private AdminManager getAuthenticatedManager(String email) {
        return adminManagerRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Manager profile not found"));
    }

    private List<Long> getAssignedEmployeeUserIds(Long managerId) {
        return adminEmployeeRepository.findByManagerId(managerId)
                .stream()
                .map(employee -> employee.getUser().getId())
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ManagerLeaveResponse> getPendingLeaves(String email) {

        AdminManager manager = getAuthenticatedManager(email);

        List<Long> employeeUserIds =
                getAssignedEmployeeUserIds(manager.getManagerId());

        if (employeeUserIds.isEmpty()) {
            return List.of();
        }

        return leaveRepository
                .findByEmployeeUserIdInAndStatusOrderByAppliedAtDesc(
                        employeeUserIds,
                        LeaveStatus.PENDING)
                .stream()
                .map(this::convertToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ManagerLeaveResponse getLeaveDetails(
            String email, Long leaveId) {

        AdminManager manager = getAuthenticatedManager(email);

        List<Long> employeeUserIds =
                getAssignedEmployeeUserIds(manager.getManagerId());

        if (employeeUserIds.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Leave application not found");
        }

        LeaveApplication leave = leaveRepository
                .findByIdAndEmployeeUserIdIn(leaveId, employeeUserIds)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Leave application not found"));

        return convertToResponse(leave);
    }

    public ManagerLeaveResponse decideLeave(
            String email, Long leaveId, String decision) {

        AdminManager manager = getAuthenticatedManager(email);

        List<Long> employeeUserIds =
                getAssignedEmployeeUserIds(manager.getManagerId());

        if (employeeUserIds.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Leave application not found");
        }

        LeaveApplication leave = leaveRepository
                .findByIdAndEmployeeUserIdIn(leaveId, employeeUserIds)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Leave application not found"));

        if (leave.getStatus() != LeaveStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only pending leave applications can be decided");
        }

        LeaveStatus newStatus;

        try {
            newStatus = LeaveStatus.valueOf(
                    decision.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Decision must be APPROVED or REJECTED");
        }

        if (newStatus != LeaveStatus.APPROVED
                && newStatus != LeaveStatus.REJECTED) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Decision must be APPROVED or REJECTED");
        }

        leave.setStatus(newStatus);

        LeaveApplication updatedLeave = leaveRepository.save(leave);

        return convertToResponse(updatedLeave);
    }

    private ManagerLeaveResponse convertToResponse(
            LeaveApplication leave) {

        AdminEmployee employee = adminEmployeeRepository
                .findByUser_Id(leave.getEmployeeUserId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Employee profile not found"));

        ManagerLeaveResponse response = new ManagerLeaveResponse();

        response.setLeaveRequestId(leave.getId());
        response.setEmployeeId(employee.getEmployeeId());
        response.setEmployeeName(employee.getEmployeeName());
        response.setEmployeeEmail(employee.getEmail());
        response.setLeaveType(leave.getLeaveType());
        response.setStartDate(leave.getStartDate());
        response.setEndDate(leave.getEndDate());
        response.setReason(leave.getReason());
        response.setStatus(leave.getStatus());
        response.setAppliedAt(leave.getAppliedAt());

        return response;
    }

@Transactional(readOnly = true)
public List<ManagerEmployeeResponse> getAssignedEmployees(String email) {

    AdminManager manager = getAuthenticatedManager(email);

    return adminEmployeeRepository
            .findByManagerId(manager.getManagerId())
            .stream()
            .map(employee -> {

                ManagerEmployeeResponse response =
                        new ManagerEmployeeResponse();

                response.setEmployeeId(employee.getEmployeeId());
                response.setEmployeeUserId(employee.getUser().getId());
                response.setEmployeeName(employee.getEmployeeName());
                response.setEmail(employee.getEmail());
                response.setDesignation(employee.getDesignation());

                return response;
            })
            .toList();
}


@Transactional(readOnly = true)
public List<ManagerLeaveResponse> getEmployeeLeaveHistory(
        String email,
        Long employeeUserId) {

    AdminManager manager = getAuthenticatedManager(email);

    // Verify that this employee belongs to the logged-in manager.
    boolean isAssigned = adminEmployeeRepository
            .findByManagerId(manager.getManagerId())
            .stream()
            .anyMatch(employee ->
                    employee.getUser().getId().equals(employeeUserId));

    if (!isAssigned) {
        throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Employee not found or not assigned to this manager");
    }

    // Fetch ALL leave statuses, not only pending requests.
    return leaveRepository
            .findByEmployeeUserIdOrderByAppliedAtDesc(employeeUserId)
            .stream()
            .map(this::convertToResponse)
            .toList();
}


}
