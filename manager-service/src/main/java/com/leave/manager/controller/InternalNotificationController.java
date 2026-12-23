
package com.leave.manager.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.leave.manager.dto.request.ManagerNotificationRequest;
import com.leave.manager.service.NotificationService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@RestController
@RequestMapping("/api/internal/notifications")
@RequiredArgsConstructor
@Slf4j
public class InternalNotificationController {

    private static final Set<String> ALLOWED_EVENT_TYPES =
            Set.of("LEAVE_APPLIED", "LEAVE_CANCELLED");

    private final NotificationService notificationService;

    @Value("${internal.service.secret}")
    private String internalServiceSecret;

    /**
     * Receives leave application and cancellation events
     * from Employee Service.
     */
    @PostMapping("/leave-events")
    public ResponseEntity<String> receiveLeaveEvent(
            @RequestHeader(value = "X-INTERNAL-SECRET", required = false)
            String suppliedSecret,
            @RequestBody(required = false) ManagerNotificationRequest request) {

        // Authenticate the calling internal service.
        if (!isValidSecret(suppliedSecret)) {
            log.warn("Rejected internal notification request: authentication failed");

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body("Invalid internal service authentication.");
        }

        // Validate request before calling the notification service.
        if (!isValidRequest(request)) {
            log.warn("Rejected internal notification request: invalid request data");

            return ResponseEntity.badRequest()
                    .body("Invalid leave notification request.");
        }

        try {
            notificationService.createManagerLeaveEvent(
                    request.getManagerId(),
                    request.getEmployeeId(),
                    request.getLeaveRequestId(),
                    request.getEventType(),
                    request.getMessage().trim()
            );

            log.info(
                    "Manager leave notification created. Manager ID: {}, Employee ID: {}, Leave ID: {}, Event: {}",
                    request.getManagerId(),
                    request.getEmployeeId(),
                    request.getLeaveRequestId(),
                    request.getEventType()
            );

            return ResponseEntity.ok(
                    "Manager notification created successfully."
            );

        } catch (RuntimeException exception) {
            log.error(
                    "Failed to create manager leave notification. Manager ID: {}, Employee ID: {}, Leave ID: {}",
                    request.getManagerId(),
                    request.getEmployeeId(),
                    request.getLeaveRequestId(),
                    exception
            );

            throw exception;
        }
    }

    /**
     * Validates required request fields and supported event types.
     */
    private boolean isValidRequest(ManagerNotificationRequest request) {

        if (request == null
                || request.getManagerId() == null
                || request.getManagerId() <= 0
                || request.getEmployeeId() == null
                || request.getEmployeeId() <= 0
                || request.getLeaveRequestId() == null
                || request.getLeaveRequestId() <= 0
                || request.getEventType() == null
                || request.getMessage() == null
                || request.getMessage().isBlank()) {
            return false;
        }

        return ALLOWED_EVENT_TYPES.contains(
                request.getEventType().trim()
        );
    }

    /**
     * Compares the supplied internal secret without ordinary string comparison.
     */
    private boolean isValidSecret(String suppliedSecret) {

        if (suppliedSecret == null
                || suppliedSecret.isBlank()
                || internalServiceSecret == null
                || internalServiceSecret.isBlank()) {
            return false;
        }

        byte[] expectedSecret =
                internalServiceSecret.getBytes(StandardCharsets.UTF_8);

        byte[] actualSecret =
                suppliedSecret.getBytes(StandardCharsets.UTF_8);

        return MessageDigest.isEqual(expectedSecret, actualSecret);
    }
}
