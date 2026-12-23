
package com.leave.manager.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leave.manager.dto.response.NotificationResponse;
import com.leave.manager.entity.ManagerDecision;
import com.leave.manager.entity.NotificationLog;
import com.leave.manager.enums.NotificationStatus;
import com.leave.manager.enums.NotificationType;
import com.leave.manager.exception.InvalidDecisionException;
import com.leave.manager.repository.NotificationLogRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Handles employee and manager notifications, including email delivery,
 * in-app notification creation, retrieval, and read-status updates.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationServiceImpl implements NotificationService {

    private static final int MAX_ERROR_MESSAGE_LENGTH = 1000;

    private static final Set<String> ALLOWED_LEAVE_EVENTS =
            Set.of("LEAVE_APPLIED", "LEAVE_CANCELLED");

    private final JavaMailSender javaMailSender;
    private final NotificationLogRepository notificationLogRepository;

    /**
     * Sends an email notification to an employee and records its delivery status.
     *
     * <p>The notification is initially marked as PENDING. After the mail
     * operation, its status is updated to SENT or FAILED.</p>
     */
    @Override
    @Transactional
    public void sendEmail(
            ManagerDecision decision,
            Long employeeId,
            String recipientEmail,
            String subject,
            String message) {

        validateNotification(decision, employeeId, message);
        validateRequiredText(recipientEmail, "Recipient email");
        validateRequiredText(subject, "Email subject");

        NotificationLog notificationLog = createDecisionNotification(
                decision,
                employeeId,
                NotificationType.EMAIL
        );

        notificationLog.setMessage(message);
        notificationLog.setNotificationStatus(NotificationStatus.PENDING);

        // Flush the pending notification before attempting email delivery.
        notificationLogRepository.saveAndFlush(notificationLog);

        try {
            SimpleMailMessage mailMessage = new SimpleMailMessage();
            mailMessage.setTo(recipientEmail);
            mailMessage.setSubject(subject);
            mailMessage.setText(message);

            javaMailSender.send(mailMessage);

            notificationLog.setNotificationStatus(NotificationStatus.SENT);
            notificationLog.setSentAt(LocalDateTime.now());
            notificationLog.setErrorMessage(null);

            notificationLogRepository.save(notificationLog);

            log.info(
                    "Email notification sent successfully. Notification ID: {}, Employee ID: {}",
                    notificationLog.getId(),
                    employeeId
            );

        } catch (MailException exception) {

            // Store the delivery failure without exposing recipient details in logs.
            String errorMessage = exception.getMessage();

            if (errorMessage != null
                    && errorMessage.length() > MAX_ERROR_MESSAGE_LENGTH) {
                errorMessage = errorMessage.substring(
                        0,
                        MAX_ERROR_MESSAGE_LENGTH
                );
            }

            notificationLog.setNotificationStatus(NotificationStatus.FAILED);
            notificationLog.setErrorMessage(errorMessage);

            notificationLogRepository.save(notificationLog);

            log.error(
                    "Email delivery failed. Notification ID: {}, Employee ID: {}",
                    notificationLog.getId(),
                    employeeId,
                    exception
            );
        }
    }

    /**
     * Creates an in-app notification for an employee after a manager decision.
     */
    @Override
    @Transactional
    public void sendInAppNotification(
            ManagerDecision decision,
            Long employeeId,
            String message) {

        validateNotification(decision, employeeId, message);

        NotificationLog notificationLog = createDecisionNotification(
                decision,
                employeeId,
                NotificationType.IN_APP
        );

        notificationLog.setMessage(message);
        notificationLog.setNotificationStatus(NotificationStatus.SENT);
        notificationLog.setSentAt(LocalDateTime.now());
        notificationLog.setIsRead(false);

        notificationLogRepository.save(notificationLog);

        log.info(
                "In-app notification created. Employee ID: {}, Notification ID: {}",
                employeeId,
                notificationLog.getId()
        );
    }

    /**
     * Creates an employee-facing notification associated with a manager decision.
     */
    private NotificationLog createDecisionNotification(
            ManagerDecision decision,
            Long employeeId,
            NotificationType notificationType) {

        NotificationLog notificationLog = new NotificationLog();

        notificationLog.setManagerDecision(decision);
        notificationLog.setLeaveRequestId(decision.getLeaveRequestId());
        notificationLog.setEmployeeId(employeeId);
        notificationLog.setManagerId(null);
        notificationLog.setNotificationType(notificationType);

        return notificationLog;
    }

    /**
     * Creates an in-app notification for a manager when an employee applies
     * for or cancels a leave request.
     */
    @Override
    @Transactional
    public void createManagerLeaveEvent(
            Long managerId,
            Long employeeId,
            Long leaveRequestId,
            String eventType,
            String message) {

        validateManagerId(managerId);
        validateEmployeeId(employeeId);
        validateLeaveRequestId(leaveRequestId);

        if (eventType == null
                || !ALLOWED_LEAVE_EVENTS.contains(eventType)) {
            throw new IllegalArgumentException(
                    "Invalid leave event type"
            );
        }

        validateRequiredText(message, "Notification message");

        NotificationLog notificationLog = new NotificationLog();

        // Leave application and cancellation events do not have manager decisions.
        notificationLog.setManagerDecision(null);

        notificationLog.setManagerId(managerId);
        notificationLog.setEmployeeId(employeeId);
        notificationLog.setLeaveRequestId(leaveRequestId);

        notificationLog.setNotificationType(NotificationType.IN_APP);
        notificationLog.setMessage(message);

        notificationLog.setNotificationStatus(NotificationStatus.SENT);
        notificationLog.setSentAt(LocalDateTime.now());
        notificationLog.setIsRead(false);

        notificationLogRepository.save(notificationLog);

        log.info(
                "Manager notification created. Event: {}, Manager ID: {}, Employee ID: {}, Leave ID: {}",
                eventType,
                managerId,
                employeeId,
                leaveRequestId
        );
    }

    /**
     * Validates the manager decision, employee ID, and notification message.
     */
    private void validateNotification(
            ManagerDecision decision,
            Long employeeId,
            String message) {

        if (decision == null
                || decision.getId() == null
                || decision.getLeaveRequestId() == null) {
            throw new IllegalArgumentException(
                    "Valid manager decision is required"
            );
        }

        validateEmployeeId(employeeId);
        validateRequiredText(message, "Notification message");
    }

    /**
     * Retrieves all successfully sent in-app notifications for an employee.
     */
    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponse> getEmployeeNotifications(
            Long employeeId) {

        validateEmployeeId(employeeId);

        return notificationLogRepository
                .findByEmployeeIdAndManagerIdIsNullAndNotificationTypeOrderByCreatedAtDesc(
                        employeeId,
                        NotificationType.IN_APP
                )
                .stream()
                .filter(notification ->
                        notification.getNotificationStatus()
                                == NotificationStatus.SENT)
                .map(this::toResponse)
                .toList();
    }

    /**
     * Returns the number of unread in-app notifications belonging to an employee.
     */
    @Override
    @Transactional(readOnly = true)
    public long getUnreadNotificationCount(Long employeeId) {

        validateEmployeeId(employeeId);

        return notificationLogRepository
                .countByEmployeeIdAndManagerIdIsNullAndNotificationTypeAndNotificationStatusAndIsReadFalse(
                        employeeId,
                        NotificationType.IN_APP,
                        NotificationStatus.SENT
                );
    }

    /**
     * Marks an employee's notification as read.
     *
     * <p>Only notifications belonging to the specified employee can be updated.
     * Already-read notifications are not saved again.</p>
     */
    @Override
    @Transactional
    public void markNotificationAsRead(
            Long notificationId,
            Long employeeId) {

        validateNotificationId(notificationId);
        validateEmployeeId(employeeId);

        NotificationLog notification = notificationLogRepository
                .findByIdAndEmployeeIdAndManagerIdIsNullAndNotificationType(
                        notificationId,
                        employeeId,
                        NotificationType.IN_APP
                )
                .orElseThrow(() ->
                        new InvalidDecisionException(
                                "Employee notification not found."
                        )
                );

        if (notification.getNotificationStatus()
                != NotificationStatus.SENT) {
            throw new InvalidDecisionException(
                    "Only sent notifications can be marked as read."
            );
        }

        if (Boolean.TRUE.equals(notification.getIsRead())) {
            log.debug(
                    "Employee notification {} is already marked as read.",
                    notificationId
            );
            return;
        }

        notification.setIsRead(true);
        notificationLogRepository.save(notification);

        log.info(
                "Employee {} marked notification {} as read.",
                employeeId,
                notificationId
        );
    }

    /**
     * Retrieves all successfully sent in-app notifications for a manager.
     */
    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponse> getManagerNotifications(
            Long managerId) {

        validateManagerId(managerId);

        log.info(
                "Fetching leave event notifications for manager ID: {}",
                managerId
        );

        List<NotificationLog> notifications =
                notificationLogRepository
                        .findByManagerIdAndNotificationTypeAndNotificationStatusOrderByCreatedAtDesc(
                                managerId,
                                NotificationType.IN_APP,
                                NotificationStatus.SENT
                        );

        log.info(
                "Found {} notification records for manager ID: {}",
                notifications.size(),
                managerId
        );

        return notifications.stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * Marks a manager's notification as read.
     *
     * <p>Verifies notification ownership before updating its read status.
     * Repeated requests for an already-read notification do not trigger
     * another database save.</p>
     */
    @Override
    @Transactional
    public void markManagerNotificationAsRead(
            Long notificationId,
            Long managerId) {

        validateNotificationId(notificationId);
        validateManagerId(managerId);

        NotificationLog notification = notificationLogRepository
                .findByIdAndManagerIdAndNotificationType(
                        notificationId,
                        managerId,
                        NotificationType.IN_APP
                )
                .orElseThrow(() ->
                        new InvalidDecisionException(
                                "Manager notification not found."
                        )
                );

        if (notification.getNotificationStatus()
                != NotificationStatus.SENT) {
            throw new InvalidDecisionException(
                    "Only sent notifications can be marked as read."
            );
        }

        if (Boolean.TRUE.equals(notification.getIsRead())) {
            log.info(
                    "Notification {} is already marked as read.",
                    notificationId
            );
            return;
        }

        notification.setIsRead(true);
        notificationLogRepository.save(notification);

        log.info(
                "Manager {} marked notification {} as read.",
                managerId,
                notificationId
        );
    }

    /**
     * Converts a notification entity into its response DTO.
     *
     * @param notification notification entity
     * @return notification response containing the entity's details
     */
    private NotificationResponse toResponse(
            NotificationLog notification) {

        return new NotificationResponse(
                notification.getId(),
                notification.getLeaveRequestId(),
                notification.getEmployeeId(),
                notification.getMessage(),
                notification.getNotificationType(),
                notification.getNotificationStatus(),
                notification.getIsRead(),
                notification.getCreatedAt(),
                notification.getSentAt()
        );
    }

    /**
     * Validates a notification ID.
     */
    private void validateNotificationId(Long notificationId) {

        if (notificationId == null || notificationId <= 0) {
            throw new InvalidDecisionException(
                    "Invalid notification ID."
            );
        }
    }

    /**
     * Validates an employee ID.
     */
    private void validateEmployeeId(Long employeeId) {

        if (employeeId == null || employeeId <= 0) {
            throw new InvalidDecisionException(
                    "Invalid employee ID."
            );
        }
    }

    /**
     * Validates a manager ID.
     */
    private void validateManagerId(Long managerId) {

        if (managerId == null || managerId <= 0) {
            throw new InvalidDecisionException(
                    "Invalid manager ID."
            );
        }
    }

    /**
     * Validates a leave request ID.
     */
    private void validateLeaveRequestId(Long leaveRequestId) {

        if (leaveRequestId == null || leaveRequestId <= 0) {
            throw new IllegalArgumentException(
                    "Invalid leave request ID"
            );
        }
    }

    /**
     * Validates that a required text value is not null or blank.
     *
     * @param value text value to validate
     * @param fieldName name of the field used in the validation message
     */
    private void validateRequiredText(String value, String fieldName) {

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    fieldName + " is required"
            );
        }
    }
}
