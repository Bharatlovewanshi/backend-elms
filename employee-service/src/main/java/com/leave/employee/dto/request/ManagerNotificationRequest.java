
package com.leave.employee.dto.request;

public class ManagerNotificationRequest {

    private Long managerId;
    private Long employeeId;
    private Long leaveRequestId;
    private String eventType;
    private String message;

    public ManagerNotificationRequest() {
    }

    public ManagerNotificationRequest(
            Long managerId,
            Long employeeId,
            Long leaveRequestId,
            String eventType,
            String message) {

        this.managerId = managerId;
        this.employeeId = employeeId;
        this.leaveRequestId = leaveRequestId;
        this.eventType = eventType;
        this.message = message;
    }

    public Long getManagerId() {
        return managerId;
    }

    public void setManagerId(Long managerId) {
        this.managerId = managerId;
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(Long employeeId) {
        this.employeeId = employeeId;
    }

    public Long getLeaveRequestId() {
        return leaveRequestId;
    }

    public void setLeaveRequestId(Long leaveRequestId) {
        this.leaveRequestId = leaveRequestId;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
