
package com.leave.employee.service;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.leave.employee.client.ManagerNotificationClient;
import com.leave.employee.dto.request.ManagerNotificationRequest;
import com.leave.employee.dto.request.LeaveApplicationRequest;
import com.leave.employee.dto.response.LeaveResponse;
import com.leave.employee.dto.response.LeaveSummaryResponse;
import com.leave.employee.entity.LeaveApplication;
import com.leave.employee.entity.User;
import com.leave.employee.enums.LeaveStatus;
import com.leave.employee.repository.LeaveRepository;
import com.leave.employee.repository.UserRepository;

import feign.FeignException;

@Service
@Transactional
public class LeaveService {

    private static final Logger logger =
            LoggerFactory.getLogger(LeaveService.class);

    private final LeaveRepository leaveRepository;
    private final UserRepository userRepository;
    private final EmployeeService employeeService;
    private final ManagerNotificationClient managerNotificationClient;

    @Value("${internal.service.secret}")
    private String internalServiceSecret;

    public LeaveService(
            LeaveRepository leaveRepository,
            UserRepository userRepository,
            EmployeeService employeeService,
            ManagerNotificationClient managerNotificationClient) {

        this.leaveRepository = leaveRepository;
        this.userRepository = userRepository;
        this.employeeService = employeeService;
        this.managerNotificationClient = managerNotificationClient;
    }

    private User getAuthenticatedUser(String email) {

        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User account not found"
                ));
    }

    // Get the Admin employee profile using the authenticated email.
    private Map<String, Object> getEmployeeProfile(String email) {

        Map<String, Object> employee =
                employeeService.getEmployeeResponseByEmail(email);

        if (employee.get("employeeId") == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Employee profile ID not found"
            );
        }

        return employee;
    }

    // Notify the assigned manager through Manager Service.
    private void sendManagerNotification(
            Map<String, Object> employee,
            Long employeeId,
            Long leaveRequestId,
            String eventType,
            String message) {

        Object managerIdValue = employee.get("managerId");

        if (managerIdValue == null) {
            logger.warn(
                    "Manager notification skipped. No manager assigned to employee ID: {}",
                    employeeId
            );
            return;
        }

        Long managerId =
                ((Number) managerIdValue).longValue();

        ManagerNotificationRequest notification =
                new ManagerNotificationRequest(
                        managerId,
                        employeeId,
                        leaveRequestId,
                        eventType,
                        message
                );

        try {

            managerNotificationClient.sendLeaveEvent(
                    internalServiceSecret,
                    notification
            );

            logger.info(
                    "Manager notification sent. Event: {}, Manager ID: {}, Leave ID: {}",
                    eventType,
                    managerId,
                    leaveRequestId
            );

        } catch (FeignException exception) {

            // Do not undo a successfully saved leave operation just
            // because the notification service is temporarily unavailable.
            logger.error(
                    "Unable to send manager notification. Event: {}, Manager ID: {}, Leave ID: {}, Status: {}",
                    eventType,
                    managerId,
                    leaveRequestId,
                    exception.status(),
                    exception
            );
        }
    }

    // Apply for leave
    public LeaveResponse applyLeave(
            String email,
            LeaveApplicationRequest request) {

        User user = getAuthenticatedUser(email);

        Map<String, Object> employee = getEmployeeProfile(email);

        Long employeeId =
                ((Number) employee.get("employeeId")).longValue();

        if (request.getStartDate() == null
                || request.getEndDate() == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Start date and end date are required"
            );
        }

        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "End date cannot be before start date"
            );
        }

        if (request.getLeaveType() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Leave type is required"
            );
        }

        if (request.getReason() == null
                || request.getReason().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Leave reason is required"
            );
        }

        LeaveApplication leave = new LeaveApplication();

        // Store both IDs.
        leave.setEmployeeId(employeeId);
        leave.setEmployeeUserId(user.getId());

        leave.setLeaveType(request.getLeaveType());
        leave.setStartDate(request.getStartDate());
        leave.setEndDate(request.getEndDate());
        leave.setReason(request.getReason().trim());
        leave.setStatus(LeaveStatus.PENDING);

        LeaveApplication savedLeave = leaveRepository.save(leave);

        // Notify the assigned manager after saving the leave.
        String employeeName =
                String.valueOf(employee.get("employeeName"));

        String message = employeeName
                + " has submitted a new leave request (Request ID: "
                + savedLeave.getId() + ").";

        sendManagerNotification(
                employee,
                employeeId,
                savedLeave.getId(),
                "LEAVE_APPLIED",
                message
        );

        return convertToResponse(savedLeave, employee);
    }

    // Get employee leave history
    @Transactional(readOnly = true)
    public List<LeaveResponse> getMyLeaveHistory(String email) {

        User user = getAuthenticatedUser(email);

        Map<String, Object> employee = getEmployeeProfile(email);

        return leaveRepository
                .findByEmployeeUserIdOrderByAppliedAtDesc(user.getId())
                .stream()
                .map(leave -> convertToResponse(leave, employee))
                .toList();
    }

    // Get leave details
    @Transactional(readOnly = true)
    public LeaveResponse getLeaveDetails(
            String email,
            Long leaveId) {

        User user = getAuthenticatedUser(email);

        Map<String, Object> employee = getEmployeeProfile(email);

        LeaveApplication leave = leaveRepository
                .findByIdAndEmployeeUserId(leaveId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Leave application not found"
                ));

        return convertToResponse(leave, employee);
    }

    // Cancel pending leave
    public LeaveResponse cancelLeave(
            String email,
            Long leaveId) {

        User user = getAuthenticatedUser(email);

        Map<String, Object> employee = getEmployeeProfile(email);

        LeaveApplication leave = leaveRepository
                .findByIdAndEmployeeUserId(leaveId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Leave application not found"
                ));

        if (leave.getStatus() != LeaveStatus.PENDING) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only pending leave applications can be cancelled"
            );
        }

        leave.setStatus(LeaveStatus.CANCELLED);

        LeaveApplication updatedLeave = leaveRepository.save(leave);

        // Notify the assigned manager about the cancellation.
        Long employeeId = updatedLeave.getEmployeeId();

        String employeeName =
                String.valueOf(employee.get("employeeName"));

        String message = employeeName
                + " has cancelled leave request (Request ID: "
                + updatedLeave.getId() + ").";

        sendManagerNotification(
                employee,
                employeeId,
                updatedLeave.getId(),
                "LEAVE_CANCELLED",
                message
        );

        return convertToResponse(updatedLeave, employee);
    }

    // Get leave summary
    @Transactional(readOnly = true)
    public LeaveSummaryResponse getLeaveSummary(String email) {

        User user = getAuthenticatedUser(email);

        Long employeeUserId = user.getId();

        long total = leaveRepository.countByEmployeeUserId(employeeUserId);

        long pending = leaveRepository.countByEmployeeUserIdAndStatus(
                employeeUserId, LeaveStatus.PENDING);

        long approved = leaveRepository.countByEmployeeUserIdAndStatus(
                employeeUserId, LeaveStatus.APPROVED);

        long rejected = leaveRepository.countByEmployeeUserIdAndStatus(
                employeeUserId, LeaveStatus.REJECTED);

        long cancelled = leaveRepository.countByEmployeeUserIdAndStatus(
                employeeUserId, LeaveStatus.CANCELLED);

        return new LeaveSummaryResponse(
                total,
                pending,
                approved,
                rejected,
                cancelled
        );
    }

    // Convert entity to response DTO
    private LeaveResponse convertToResponse(
            LeaveApplication leave,
            Map<String, Object> employee) {

        LeaveResponse response = new LeaveResponse();

        response.setLeaveRequestId(leave.getId());

        // Return Admin employee profile ID, not User account ID.
        response.setEmployeeId(leave.getEmployeeId());

        response.setEmployeeName(
                String.valueOf(employee.get("employeeName"))
        );

        response.setLeaveType(leave.getLeaveType());
        response.setStartDate(leave.getStartDate());
        response.setEndDate(leave.getEndDate());
        response.setReason(leave.getReason());
        response.setStatus(leave.getStatus());
        response.setAppliedAt(leave.getAppliedAt());

        return response;
    }
}
