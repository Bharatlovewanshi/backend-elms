package com.leave.employee.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import com.leave.employee.dto.response.ManagerEmployeeResponse;
import com.leave.employee.dto.response.ManagerLeaveResponse;
import com.leave.employee.service.ManagerLeaveService;

@RestController
@RequestMapping("/api/manager/leaves")
public class ManagerLeaveController {

    private final ManagerLeaveService managerLeaveService;

    public ManagerLeaveController(
            ManagerLeaveService managerLeaveService) {
        this.managerLeaveService = managerLeaveService;
    }

    // Get pending leave requests
    @GetMapping("/pending")
    public ResponseEntity<List<ManagerLeaveResponse>> getPendingLeaves(
            Authentication authentication) {

        return ResponseEntity.ok(
                managerLeaveService.getPendingLeaves(
                        authentication.getName()));
    }

    // Get leave details
    @GetMapping("/{leaveId}")
    public ResponseEntity<ManagerLeaveResponse> getLeaveDetails(
            @PathVariable Long leaveId,
            Authentication authentication) {

        return ResponseEntity.ok(
                managerLeaveService.getLeaveDetails(
                        authentication.getName(), leaveId));
    }

    // Approve or reject leave
    @PatchMapping("/{leaveId}/decision")
    public ResponseEntity<ManagerLeaveResponse> decideLeave(
            @PathVariable Long leaveId,
            @RequestParam String decision,
            Authentication authentication) {

        return ResponseEntity.ok(
                managerLeaveService.decideLeave(
                        authentication.getName(),
                        leaveId,
                        decision));
    }
    

	@GetMapping("/employees")
	public List<ManagerEmployeeResponse> getAssignedEmployees(
	        Authentication authentication) {
	
	    return managerLeaveService.getAssignedEmployees(
	            authentication.getName());
	}
	
	@GetMapping("/employees/{employeeUserId}/history")
	public List<ManagerLeaveResponse> getEmployeeLeaveHistory(
	        @PathVariable Long employeeUserId,
	        Authentication authentication) {
	
	    return managerLeaveService.getEmployeeLeaveHistory(
	            authentication.getName(),
	            employeeUserId);
	}

}