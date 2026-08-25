package com.devgraph.controller;

import com.devgraph.dto.ApiErrorResponse;
import com.devgraph.dto.role.JobRoleDetailResponse;
import com.devgraph.dto.role.JobRoleResponse;
import com.devgraph.service.JobRoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The career targets a user can aim at. */
@RestController
@RequestMapping("/api/roles")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Job roles", description = "Available target roles and the skills they require")
public class JobRoleController {

    private final JobRoleService jobRoleService;

    public JobRoleController(JobRoleService jobRoleService) {
        this.jobRoleService = jobRoleService;
    }

    @GetMapping
    @Operation(summary = "List all job roles")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Roles returned"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<List<JobRoleResponse>> getAllRoles() {
        return ResponseEntity.ok(jobRoleService.getAllRoles());
    }

    @GetMapping("/{roleId}")
    @Operation(summary = "Get one role with its required skills",
            description = "Follows REQUIRES to the role's skills and HIRES_FOR back to the companies hiring for it.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Role returned"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Role not found",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<JobRoleDetailResponse> getRole(
            @Parameter(description = "JobRole node id", example = "role-java-backend")
            @PathVariable String roleId) {
        return ResponseEntity.ok(jobRoleService.getRoleDetail(roleId));
    }
}
