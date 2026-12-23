
package com.leave.manager.controller;

import java.util.List;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import com.leave.manager.dto.response.NotificationResponse;
import com.leave.manager.exception.InvalidDecisionException;
import com.leave.manager.security.JwtService;
import com.leave.manager.service.NotificationService;

import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@Slf4j
@Validated
public class NotificationController {

    private final NotificationService notificationService;
    private final JwtService jwtService;
    private final JdbcTemplate jdbcTemplate;

    /**
     * Retrieves notifications belonging to the authenticated employee.
     */
    @GetMapping
    public ResponseEntity<List<NotificationResponse>> getEmployeeNotifications(
            Authentication authentication) {

        Long employeeId = getAuthenticatedEmployeeId(authentication);

        List<NotificationResponse> notifications =
                notificationService.getEmployeeNotifications(employeeId);

        log.debug(
                "Employee notifications retrieved. Employee ID: {}, Count: {}",
                employeeId,
                notifications == null ? 0 : notifications.size()
        );

        return ResponseEntity.ok(
                notifications == null ? List.of() : notifications
        );
    }

    /**
     * Retrieves the unread notification count for the authenticated employee.
     */
    @GetMapping("/unread-count")
    public ResponseEntity<Long> getUnreadNotificationCount(
            Authentication authentication) {

        Long employeeId = getAuthenticatedEmployeeId(authentication);

        Long unreadCount =
                notificationService.getUnreadNotificationCount(employeeId);

        return ResponseEntity.ok(
                unreadCount == null ? 0L : unreadCount
        );
    }

    /**
     * Marks an employee notification as read.
     */
    @PatchMapping("/{notificationId}/read")
    public ResponseEntity<String> markAsRead(
            @PathVariable @Positive Long notificationId,
            Authentication authentication) {

        Long employeeId = getAuthenticatedEmployeeId(authentication);

        notificationService.markNotificationAsRead(
                notificationId,
                employeeId
        );

        log.info(
                "Employee notification marked as read. Employee ID: {}, Notification ID: {}",
                employeeId,
                notificationId
        );

        return ResponseEntity.ok("Notification marked as read");
    }

    /**
     * Retrieves notifications belonging to the authenticated manager.
     */
    @GetMapping("/manager")
    public ResponseEntity<List<NotificationResponse>> getManagerNotifications(
            Authentication authentication) {

        Long managerId = getAuthenticatedManagerId(authentication);

        List<NotificationResponse> notifications =
                notificationService.getManagerNotifications(managerId);

        log.debug(
                "Manager notifications retrieved. Manager ID: {}, Count: {}",
                managerId,
                notifications == null ? 0 : notifications.size()
        );

        return ResponseEntity.ok(
                notifications == null ? List.of() : notifications
        );
    }

    /**
     * Marks a manager notification as read.
     */
    @PatchMapping("/manager/{notificationId}/read")
    public ResponseEntity<String> markManagerNotificationAsRead(
            @PathVariable @Positive Long notificationId,
            Authentication authentication) {

        Long managerId = getAuthenticatedManagerId(authentication);

        notificationService.markManagerNotificationAsRead(
                notificationId,
                managerId
        );

        log.info(
                "Manager notification marked as read. Manager ID: {}, Notification ID: {}",
                managerId,
                notificationId
        );

        return ResponseEntity.ok(
                "Manager notification marked as read successfully."
        );
    }

    /**
     * Resolves the employee profile ID using the authenticated JWT user ID.
     */
    private Long getAuthenticatedEmployeeId(Authentication authentication) {

        Long userId =
                jwtService.extractUserIdFromAuthentication(authentication);

        try {
            Long employeeId = jdbcTemplate.queryForObject(
                    "SELECT employee_id FROM admin_employees WHERE user_id = ?",
                    Long.class,
                    userId
            );

            if (employeeId == null || employeeId <= 0) {
                throw new InvalidDecisionException(
                        "Employee profile not found"
                );
            }

            return employeeId;

        } catch (EmptyResultDataAccessException exception) {
            log.warn(
                    "Employee profile not found for authenticated user ID: {}",
                    userId
            );

            throw new InvalidDecisionException(
                    "Employee profile not found"
            );
        }
    }

    /**
     * Resolves the authenticated manager's profile ID.
     */
    private Long getAuthenticatedManagerId(Authentication authentication) {

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication.getAuthorities() == null
                || authentication.getAuthorities().stream()
                        .noneMatch(authority ->
                                authority != null
                                        && "ROLE_MANAGER".equals(
                                                authority.getAuthority()))) {

            throw new InvalidDecisionException(
                    "Manager authentication is required"
            );
        }

        String email = authentication.getName();

        if (email == null || email.isBlank()) {
            throw new InvalidDecisionException(
                    "Manager authentication details are unavailable"
            );
        }

        try {
            Long managerId = jdbcTemplate.queryForObject(
                    "SELECT manager_id FROM admin_managers WHERE email = ?",
                    Long.class,
                    email
            );

            if (managerId == null || managerId <= 0) {
                throw new InvalidDecisionException(
                        "Manager profile not found"
                );
            }

            return managerId;

        } catch (EmptyResultDataAccessException exception) {
            log.warn("Manager profile not found for authenticated account");

            throw new InvalidDecisionException(
                    "Manager profile not found"
            );
        }
    }
}
