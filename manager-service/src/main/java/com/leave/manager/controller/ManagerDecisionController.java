
package com.leave.manager.controller;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import com.leave.manager.dto.request.ManagerDecisionRequest;
import com.leave.manager.dto.response.ApiResponse;
import com.leave.manager.dto.response.ManagerDecisionResponse;
import com.leave.manager.dto.response.PendingLeaveResponse;
import com.leave.manager.service.ManagerDecisionService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Validated
@RestController
@RequestMapping("/api/manager/decisions")
@RequiredArgsConstructor
@Slf4j
public class ManagerDecisionController {

    private final ManagerDecisionService managerDecisionService;

    /**
     * Processes a manager's leave approval or rejection decision.
     */
    @PostMapping
    public ResponseEntity<ApiResponse<ManagerDecisionResponse>> processDecision(
            @Valid @RequestBody ManagerDecisionRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {

        if (authorization == null || authorization.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ApiResponse<>(
                            false,
                            "Authorization header is required",
                            null
                    ));
        }

        ManagerDecisionResponse response =
                managerDecisionService.processDecision(
                        request,
                        authorization
                );

        log.info(
                "Manager leave decision processed successfully. Leave Request ID: {}",
                request.getLeaveRequestId()
        );

        ApiResponse<ManagerDecisionResponse> apiResponse =
                new ApiResponse<>(
                        true,
                        "Leave decision processed successfully",
                        response
                );

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(apiResponse);
    }

    /**
     * Retrieves pending leave requests assigned to the authenticated manager.
     */
    @GetMapping("/pending")
    public ResponseEntity<ApiResponse<List<PendingLeaveResponse>>> getPendingLeaveRequests(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {

        if (authorization == null || authorization.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ApiResponse<>(
                            false,
                            "Authorization header is required",
                            null
                    ));
        }

        List<PendingLeaveResponse> response =
                managerDecisionService.getPendingLeaveRequests(
                        authorization
                );

        if (response == null) {
            response = List.of();
        }

        log.debug(
                "Pending leave requests retrieved. Total records: {}",
                response.size()
        );

        ApiResponse<List<PendingLeaveResponse>> apiResponse =
                new ApiResponse<>(
                        true,
                        "Pending leave requests retrieved successfully",
                        response
                );

        return ResponseEntity.ok(apiResponse);
    }

    /**
     * Retrieves decision history belonging to the authenticated manager.
     */
    @GetMapping("/history")
    public ResponseEntity<ApiResponse<List<ManagerDecisionResponse>>> getManagerDecisions(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {

        if (authorization == null || authorization.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ApiResponse<>(
                            false,
                            "Authorization header is required",
                            null
                    ));
        }

        List<ManagerDecisionResponse> response =
                managerDecisionService.getManagerDecisions(
                        authorization
                );

        if (response == null) {
            response = List.of();
        }

        log.debug(
                "Manager decision history retrieved. Total records: {}",
                response.size()
        );

        ApiResponse<List<ManagerDecisionResponse>> apiResponse =
                new ApiResponse<>(
                        true,
                        "Manager decision history retrieved successfully",
                        response
                );

        return ResponseEntity.ok(apiResponse);
    }
}
