
package com.leave.manager.client;

import java.util.List;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import com.leave.manager.dto.response.PendingLeaveResponse;
import com.leave.manager.dto.response.ManagerEmployeeResponse;
import com.leave.manager.dto.response.ManagerLeaveHistoryResponse;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Validated
@FeignClient(
        name = "employee-service",
        url = "${employee.service.url}"
)
public interface EmployeeServiceClient {

    /**
     * Retrieves pending leave requests assigned to the authenticated manager.
     */
    @GetMapping("/api/manager/leaves/pending")
    List<PendingLeaveResponse> getPendingLeaves(
            @RequestHeader("Authorization")
            @NotBlank String authorization
    );

    /**
     * Approves or rejects a leave application in Employee Service.
     */
    @PatchMapping("/api/manager/leaves/{leaveId}/decision")
    PendingLeaveResponse decideLeave(
            @PathVariable("leaveId")
            @NotNull @Positive Long leaveId,

            @RequestParam("decision")
            @NotBlank String decision,

            @RequestHeader("Authorization")
            @NotBlank String authorization
    );

    /**
     * Retrieves details of a specific leave request.
     */
    @GetMapping("/api/manager/leaves/{leaveId}")
    PendingLeaveResponse getLeaveDetails(
            @PathVariable("leaveId")
            @NotNull @Positive Long leaveId,

            @RequestHeader("Authorization")
            @NotBlank String authorization
    );

    /**
     * Retrieves employees assigned to the authenticated manager.
     */
    @GetMapping("/api/manager/leaves/employees")
    List<ManagerEmployeeResponse> getMyEmployees(
            @RequestHeader("Authorization")
            @NotBlank String authorization
    );

    /**
     * Retrieves complete leave history for an assigned employee.
     */
    @GetMapping("/api/manager/leaves/employees/{employeeUserId}/history")
    List<ManagerLeaveHistoryResponse> getEmployeeLeaveHistory(
            @PathVariable("employeeUserId")
            @NotNull @Positive Long employeeUserId,

            @RequestHeader("Authorization")
            @NotBlank String authorization
    );
}
