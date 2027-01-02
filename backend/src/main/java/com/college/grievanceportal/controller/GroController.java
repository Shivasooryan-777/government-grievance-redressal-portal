package com.college.grievanceportal.controller;

import com.college.grievanceportal.dto.ApiResponse;
import com.college.grievanceportal.dto.GrievanceResponseDto;
import com.college.grievanceportal.dto.PriorityUpdateDto;
import com.college.grievanceportal.dto.StatusUpdateDto;
import com.college.grievanceportal.dto.TransferRequestDto;
import com.college.grievanceportal.model.entity.User;
import com.college.grievanceportal.service.GrievanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for Grievance Redressal Officers (GRO) to manage departmental workflows.
 */
@RestController
@RequestMapping("/api/gro")
@RequiredArgsConstructor
@Tag(name = "GRO Management", description = "Endpoints for Grievance Redressal Officers to manage and resolve grievances")
public class GroController {

    private final GrievanceService grievanceService;

    @GetMapping("/queue")
    @PreAuthorize("hasRole('GRO')")
    @Operation(
            summary = "Get departmental grievance queue",
            description = "Retrieves prioritized grievance queue for the authenticated GRO's department. Returns everything unless page (from 0) or size (up to 100) is given. Restricted to GRO role."
    )
    public ResponseEntity<ApiResponse<List<GrievanceResponseDto>>> getQueue(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.list("Queue retrieved successfully",
                grievanceService.getQueueForGro(extractIdentifier(authentication), PageRequests.of(page, size))));
    }

    @GetMapping("/grievances/{id}")
    @PreAuthorize("hasRole('GRO')")
    @Operation(
            summary = "Get one grievance of the officer's department",
            description = "Retrieves a single open or closed grievance with its history. Restricted to officers of the grievance's department."
    )
    public ResponseEntity<ApiResponse<GrievanceResponseDto>> getGrievance(
            @PathVariable Long id,
            Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success("Grievance retrieved successfully",
                grievanceService.getGrievanceForGro(id, extractIdentifier(authentication))));
    }

    @PatchMapping("/grievances/{id}/status")
    @PreAuthorize("hasRole('GRO')")
    @Operation(
            summary = "Update grievance status and record resolution",
            description = "Updates grievance status (e.g. IN_PROGRESS, RESOLVED, REJECTED), appends an audit resolution log, and triggers citizen notification. Restricted to GRO role."
    )
    public ResponseEntity<ApiResponse<GrievanceResponseDto>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody StatusUpdateDto dto,
            Authentication authentication) {

        GrievanceResponseDto updated = grievanceService.updateStatus(
            id, dto.getStatus(), dto.getRemarks(), dto.getActionTaken(), extractIdentifier(authentication));
        return ResponseEntity.ok(ApiResponse.success("Status updated successfully", updated));
    }

    @PostMapping("/grievances/{id}/transfer")
    @PreAuthorize("hasRole('GRO')")
    @Operation(
            summary = "Transfer a grievance to another department",
            description = "Moves an open grievance from the officer's own department to another one, with a reason. Restricted to GRO role."
    )
    public ResponseEntity<ApiResponse<GrievanceResponseDto>> transfer(
            @PathVariable Long id,
            @Valid @RequestBody TransferRequestDto dto,
            Authentication authentication) {
        GrievanceResponseDto updated = grievanceService.transfer(
                id, dto.departmentId(), dto.reason(), extractIdentifier(authentication));
        return ResponseEntity.ok(ApiResponse.success("Grievance transferred successfully", updated));
    }

    @PatchMapping("/grievances/{id}/priority")
    @PreAuthorize("hasRole('GRO')")
    @Operation(
            summary = "Raise grievance priority",
            description = "Raises the priority of an open grievance in the officer's own department. Priority cannot be lowered. Restricted to GRO role."
    )
    public ResponseEntity<ApiResponse<GrievanceResponseDto>> raisePriority(
            @PathVariable Long id,
            @Valid @RequestBody PriorityUpdateDto dto,
            Authentication authentication) {
        GrievanceResponseDto updated = grievanceService.raisePriority(
                id, dto.priority(), extractIdentifier(authentication));
        return ResponseEntity.ok(ApiResponse.success("Priority raised successfully", updated));
    }

    /**
     * The JWT filter stores the full User entity as the principal, so
     * authentication.getName() would return the entity's toString() instead
     * of the email. We therefore read the email straight from the principal.
     */
    private String extractIdentifier(Authentication authentication) {
        Object principal = authentication.getPrincipal();
        if (principal instanceof User user) {
            return user.getEmail();
        }
        return authentication.getName();
    }
}