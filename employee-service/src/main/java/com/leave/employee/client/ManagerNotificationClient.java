
package com.leave.employee.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

import com.leave.employee.dto.request.ManagerNotificationRequest;

@FeignClient(
        name = "manager-notification-service",
        url = "${manager.service.url}"
)
public interface ManagerNotificationClient {

    @PostMapping("/api/internal/notifications/leave-events")
    void sendLeaveEvent(
            @RequestHeader("X-INTERNAL-SECRET") String secret,
            @RequestBody ManagerNotificationRequest request
    );
}
