package com.leave.manager.service;

import java.util.List;
import java.util.Objects;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leave.manager.client.EmployeeServiceClient;
import com.leave.manager.dto.request.ManagerDecisionRequest;
import com.leave.manager.dto.response.ManagerDecisionResponse;
import com.leave.manager.dto.response.PendingLeaveResponse;
import com.leave.manager.entity.ManagerDecision;
import com.leave.manager.enums.DecisionType;
import com.leave.manager.exception.InvalidDecisionException;
import com.leave.manager.exception.ServiceCommunicationException;
import com.leave.manager.repository.ManagerDecisionRepository;
import com.leave.manager.security.JwtService;

import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import jakarta.annotation.PostConstruct;

/**
 * Implements manager leave decision operations.
 *
 * <p>Responsible for validating manager requests, communicating with
 * Employee Service, saving manager decisions, sending notifications,
 * and retrieving manager decision history.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ManagerDecisionServiceImpl implements ManagerDecisionService {

    private final ManagerDecisionRepository managerDecisionRepository;
    private final EmployeeServiceClient employeeServiceClient;
    private final NotificationService notificationService;
    private final JwtService jwtService;
    private final JdbcTemplate jdbcTemplate;

    /**
     * Processes a manager's approval or rejection of a leave request.
     *
     * <p>Verifies manager identity, checks the pending leave request,
     * updates Employee Service, persists the decision, and triggers
     * employee notifications.</p>
     *
     * @param request manager decision request
     * @param authorization authenticated manager's Bearer token
     * @return saved manager decision with associated leave details
     */
    @Override
    @Transactional
    public ManagerDecisionResponse processDecision(
            ManagerDecisionRequest request,
            String authorization) {

        // Validate the incoming request before processing.
        validateRequest(request);

        // Resolve the manager's actual database ID.
        Long managerId = extractManagerId(authorization);

        Long leaveRequestId = request.getLeaveRequestId();
        DecisionType decisionType = request.getDecision();

        // A rejection must always include a meaningful reason.
        if (decisionType == DecisionType.REJECTED
                && (request.getRejectionReason() == null
                || request.getRejectionReason().isBlank())) {

            throw new InvalidDecisionException(
                    "Rejection reason is required when rejecting a leave request"
            );
        }

        // Prevent processing a leave request that already has a decision.
        if (managerDecisionRepository
                .findByLeaveRequestId(leaveRequestId)
                .isPresent()) {

            throw new InvalidDecisionException(
                    "A decision already exists for leave request ID: "
                            + leaveRequestId
            );
        }

        // Verify that the leave request is pending and assigned to this manager.
        PendingLeaveResponse pendingLeave = getPendingLeave(
                leaveRequestId,
                authorization
        );

        validatePendingLeave(pendingLeave, leaveRequestId);

        // Update the leave status in Employee Service first.
        PendingLeaveResponse updatedLeave;

        try {
            updatedLeave = employeeServiceClient.decideLeave(
                    leaveRequestId,
                    decisionType.name(),
                    authorization
            );

            log.info(
                    "Employee Service updated leave request {} to {}",
                    leaveRequestId,
                    decisionType
            );

        } catch (FeignException exception) {

            log.error(
                    "Employee Service decision update failed. Leave ID: {}, HTTP Status: {}",
                    leaveRequestId,
                    exception.status(),
                    exception
            );

            throw new ServiceCommunicationException(
                    "Unable to update leave status in Employee Service. "
                            + "HTTP Status: " + exception.status(),
                    exception
            );
        }

        // Verify that Employee Service returned the expected leave details.
        validateUpdatedLeave(updatedLeave, leaveRequestId,
                pendingLeave.getEmployeeId());

        // Persist the manager's decision after Employee Service succeeds.
        ManagerDecision decision = new ManagerDecision();

        decision.setLeaveRequestId(leaveRequestId);
        decision.setManagerId(managerId);
        decision.setDecision(decisionType);

        decision.setRejectionReason(
                decisionType == DecisionType.REJECTED
                        ? request.getRejectionReason().trim()
                        : null
        );

        ManagerDecision savedDecision;

        try {
            savedDecision = managerDecisionRepository.saveAndFlush(decision);

        } catch (DataIntegrityViolationException exception) {

            // The database constraint protects against concurrent duplicate decisions.
            log.warn(
                    "Duplicate decision detected for leave request {}",
                    leaveRequestId
            );

            throw new InvalidDecisionException(
                    "A decision already exists for leave request ID: "
                            + leaveRequestId
            );
        }

        // Notification failures are handled separately from the decision flow.
        sendDecisionNotifications(savedDecision, updatedLeave);

        log.info(
                "Manager {} successfully processed leave request {} with decision {}",
                managerId,
                leaveRequestId,
                decisionType
        );

        return mapToResponse(savedDecision, authorization);
    }

    /**
     * Validates the incoming manager decision request.
     *
     * @param request request to validate
     */
    private void validateRequest(ManagerDecisionRequest request) {

        if (request == null
                || request.getLeaveRequestId() == null
                || request.getLeaveRequestId() <= 0
                || request.getDecision() == null) {

            throw new InvalidDecisionException(
                    "Valid leave request ID and decision are required"
            );
        }

        if (request.getDecision() != DecisionType.APPROVED
                && request.getDecision() != DecisionType.REJECTED) {

            throw new InvalidDecisionException(
                    "Invalid leave decision"
            );
        }
    }

    /**
     * Retrieves a pending leave request assigned to the authenticated manager.
     *
     * @param leaveRequestId leave request identifier
     * @param authorization authenticated manager's Bearer token
     * @return matching pending leave request
     */
    private PendingLeaveResponse getPendingLeave(
            Long leaveRequestId,
            String authorization) {

        try {
            List<PendingLeaveResponse> pendingLeaves =
                    employeeServiceClient.getPendingLeaves(authorization);

            if (pendingLeaves == null) {
                throw new ServiceCommunicationException(
                        "Employee Service returned an empty pending leave response"
                );
            }

            return pendingLeaves.stream()
                    .filter(Objects::nonNull)
                    .filter(leave ->
                            leaveRequestId.equals(leave.getLeaveRequestId()))
                    .findFirst()
                    .orElseThrow(() -> new InvalidDecisionException(
                            "Pending leave request not found for this manager"
                    ));

        } catch (FeignException exception) {

            log.error(
                    "Failed to retrieve pending leave from Employee Service. "
                            + "Leave ID: {}, HTTP Status: {}",
                    leaveRequestId,
                    exception.status(),
                    exception
            );

            throw new ServiceCommunicationException(
                    "Unable to retrieve employee leave details from Employee Service. "
                            + "HTTP Status: " + exception.status(),
                    exception
            );
        }
    }

    /**
     * Validates the leave details received from Employee Service.
     *
     * @param leave pending leave response
     * @param leaveRequestId expected leave request ID
     */
    private void validatePendingLeave(
            PendingLeaveResponse leave,
            Long leaveRequestId) {

        if (leave == null
                || leave.getLeaveRequestId() == null
                || !leaveRequestId.equals(leave.getLeaveRequestId())
                || leave.getEmployeeId() == null
                || leave.getEmployeeId() <= 0) {

            throw new ServiceCommunicationException(
                    "Employee Service returned incomplete leave details"
            );
        }
    }

    /**
     * Validates the response received after updating the leave status.
     *
     * <p>Ensures Employee Service returned details for the same leave
     * request and employee that were originally validated.</p>
     *
     * @param updatedLeave updated leave response
     * @param leaveRequestId expected leave request ID
     * @param employeeId expected employee ID
     */
    private void validateUpdatedLeave(
            PendingLeaveResponse updatedLeave,
            Long leaveRequestId,
            Long employeeId) {

        if (updatedLeave == null
                || updatedLeave.getLeaveRequestId() == null
                || !leaveRequestId.equals(updatedLeave.getLeaveRequestId())
                || updatedLeave.getEmployeeId() == null
                || !employeeId.equals(updatedLeave.getEmployeeId())) {

            throw new ServiceCommunicationException(
                    "Employee Service returned invalid leave details after updating the status"
            );
        }
    }

    /**
     * Sends in-app and email notifications after a manager decision.
     *
     * @param decision saved manager decision
     * @param leave updated leave details
     */
    private void sendDecisionNotifications(
            ManagerDecision decision,
            PendingLeaveResponse leave) {

        String decisionStatus = decision.getDecision().name();

        String employeeName = leave.getEmployeeName();

        if (employeeName == null || employeeName.isBlank()) {
            employeeName = "Employee";
        }

        StringBuilder messageBuilder = new StringBuilder();

        messageBuilder.append("Dear ")
                .append(employeeName)
                .append(",\n\n");

        messageBuilder.append("Your leave request has been ")
                .append(decisionStatus.toLowerCase())
                .append(".\n\n");

        messageBuilder.append("Leave Request Details:\n")
                .append("Request ID: ")
                .append(decision.getLeaveRequestId())
                .append("\n")
                .append("Leave Type: ")
                .append(leave.getLeaveType())
                .append("\n")
                .append("Start Date: ")
                .append(leave.getStartDate())
                .append("\n")
                .append("End Date: ")
                .append(leave.getEndDate())
                .append("\n")
                .append("Decision: ")
                .append(decisionStatus)
                .append("\n");

        if (decision.getDecision() == DecisionType.REJECTED) {

            messageBuilder.append("Rejection Reason: ")
                    .append(decision.getRejectionReason())
                    .append("\n");
        }

        messageBuilder.append("\nRegards,\n")
                .append("Employee Leave Management System");

        String message = messageBuilder.toString();

        // Create the employee's in-app notification.
        try {
            notificationService.sendInAppNotification(
                    decision,
                    leave.getEmployeeId(),
                    message
            );

        } catch (RuntimeException exception) {

            log.error(
                    "Failed to create in-app notification for leave request {}",
                    decision.getLeaveRequestId(),
                    exception
            );
        }

        // Skip email delivery if the employee does not have an email address.
        if (leave.getEmployeeEmail() == null
                || leave.getEmployeeEmail().isBlank()) {

            log.warn(
                    "Employee email is missing for leave request {}. "
                            + "Email notification skipped.",
                    decision.getLeaveRequestId()
            );

            return;
        }

        String subject = "Leave Request #"
                + decision.getLeaveRequestId()
                + " - " + decisionStatus;

        // Send the email notification independently of in-app notification delivery.
        try {
            notificationService.sendEmail(
                    decision,
                    leave.getEmployeeId(),
                    leave.getEmployeeEmail(),
                    subject,
                    message
            );

        } catch (RuntimeException exception) {

            log.error(
                    "Failed to send email notification for leave request {}",
                    decision.getLeaveRequestId(),
                    exception
            );
        }
    }

    /**
     * Retrieves pending leave requests for the authenticated manager.
     *
     * @param authorization authenticated manager's Bearer token
     * @return pending leave requests, or an empty list if no response is returned
     */
    @Override
    public List<PendingLeaveResponse> getPendingLeaveRequests(
            String authorization) {

        // Ensure that the caller is an authenticated manager.
        extractManagerId(authorization);

        try {
            List<PendingLeaveResponse> response =
                    employeeServiceClient.getPendingLeaves(authorization);

            return response == null ? List.of() : response;

        } catch (FeignException exception) {

            log.error(
                    "Failed to retrieve pending leaves. HTTP Status: {}",
                    exception.status(),
                    exception
            );

            throw new ServiceCommunicationException(
                    "Unable to retrieve pending leave requests from Employee Service. "
                            + "HTTP Status: " + exception.status(),
                    exception
            );
        }
    }

    /**
     * Retrieves decision history belonging to the authenticated manager.
     *
     * @param authorization authenticated manager's Bearer token
     * @return manager's decision history
     */
    @Override
    @Transactional(readOnly = true)
    public List<ManagerDecisionResponse> getManagerDecisions(
            String authorization) {

        Long managerId = extractManagerId(authorization);

        return managerDecisionRepository.findByManagerId(managerId)
                .stream()
                .map(decision -> mapToResponse(decision, authorization))
                .toList();
    }

    /**
     * Extracts the actual manager ID from the admin_managers table
     * using the email stored in the authenticated JWT.
     *
     * <p>The JWT user ID is not assumed to be the same as the
     * admin_managers manager ID.</p>
     *
     * @param authorization authenticated manager's Bearer token
     * @return actual manager database ID
     */
    private Long extractManagerId(String authorization) {

        if (authorization == null
                || !authorization.startsWith("Bearer ")
                || authorization.substring(7).isBlank()) {

            throw new InvalidDecisionException(
                    "Valid Bearer token is required"
            );
        }

        try {
            String token = authorization.substring(7).trim();

            // Verify token signature, expiration, and required claims.
            if (!jwtService.isTokenValid(token)
                    || !"MANAGER".equals(jwtService.extractRole(token))) {

                throw new InvalidDecisionException(
                        "Only authenticated managers can perform this operation"
                );
            }

            String email = jwtService.extractEmail(token);

            if (email == null || email.isBlank()) {
                throw new InvalidDecisionException(
                        "Manager email is missing from authentication token"
                );
            }

            // Resolve the manager's actual database ID using the JWT email.
            Long managerId = jdbcTemplate.queryForObject(
                    "SELECT manager_id FROM admin_managers WHERE email = ?",
                    Long.class,
                    email
            );

            if (managerId == null || managerId <= 0) {
                throw new InvalidDecisionException(
                        "Invalid manager ID"
                );
            }

            log.info(
                    "Authenticated manager identity resolved successfully. Manager ID: {}",
                    managerId
            );

            return managerId;

        } catch (InvalidDecisionException exception) {

            throw exception;

        } catch (EmptyResultDataAccessException exception) {

            throw new InvalidDecisionException(
                    "Manager profile not found for authenticated email"
            );

        } catch (DataAccessException exception) {

            log.error(
                    "Database error occurred while resolving manager identity",
                    exception
            );

            throw new ServiceCommunicationException(
                    "Unable to retrieve manager profile from the database",
                    exception
            );

        } catch (Exception exception) {

            log.warn(
                    "Manager authentication validation failed. Exception type: {}",
                    exception.getClass().getSimpleName()
            );

            throw new InvalidDecisionException(
                    "Invalid authentication token or manager profile"
            );
        }
    }

    /**
     * Converts a manager decision entity into its response DTO.
     *
     * <p>Fetches additional leave details from Employee Service.
     * If the remote service is unavailable, the decision information
     * is still returned without the additional leave details.</p>
     *
     * @param decision manager decision entity
     * @param authorization authenticated manager's Bearer token
     * @return populated manager decision response
     */
    private ManagerDecisionResponse mapToResponse(
            ManagerDecision decision,
            String authorization) {

        ManagerDecisionResponse response = new ManagerDecisionResponse();

        response.setId(decision.getId());
        response.setLeaveRequestId(decision.getLeaveRequestId());
        response.setManagerId(decision.getManagerId());
        response.setDecision(decision.getDecision());
        response.setRejectionReason(decision.getRejectionReason());
        response.setDecisionAt(decision.getDecisionAt());

        try {
            PendingLeaveResponse leave =
                    employeeServiceClient.getLeaveDetails(
                            decision.getLeaveRequestId(),
                            authorization
                    );

            if (leave != null) {
                response.setEmployeeId(leave.getEmployeeId());
                response.setEmployeeName(leave.getEmployeeName());
                response.setEmployeeEmail(leave.getEmployeeEmail());
                response.setLeaveType(leave.getLeaveType());
                response.setStartDate(leave.getStartDate());
                response.setEndDate(leave.getEndDate());
                response.setReason(leave.getReason());
                response.setStatus(leave.getStatus());
            }

        } catch (FeignException exception) {

            log.error(
                    "Unable to fetch leave details for request {}. HTTP status: {}",
                    decision.getLeaveRequestId(),
                    exception.status(),
                    exception
            );
        }

        return response;
    }
    
    @Value("${employee.service.url}")
    private String employeeServiceUrl;

    @PostConstruct
    public void logEmployeeServiceUrl() {
        log.info("Resolved Employee Service URL: {}", employeeServiceUrl);
    }
}
