package com.devgraph.controller;

import com.devgraph.dto.ApiErrorResponse;
import com.devgraph.dto.role.JobRoleResponse;
import com.devgraph.dto.skill.SkillResponse;
import com.devgraph.dto.user.SkillGapResponse;
import com.devgraph.dto.user.UserProfileResponse;
import com.devgraph.security.AuthenticatedUser;
import com.devgraph.service.SkillService;
import com.devgraph.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in user's own profile and graph edges.
 *
 * <p>Every route is scoped to {@code /me} and reads the acting user from the verified JWT
 * principal. There is deliberately no {@code /api/users/{id}} route, so one user can never
 * address another user's node.
 */
@RestController
@RequestMapping("/api/users/me")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "User", description = "Profile, skills, target role and skill-gap analysis for the signed-in user")
public class UserController {

    private final UserService userService;
    private final SkillService skillService;

    public UserController(UserService userService, SkillService skillService) {
        this.userService = userService;
        this.skillService = skillService;
    }

    @GetMapping
    @Operation(summary = "Get the signed-in user's profile",
            description = "Returns the user with their TARGETS role and all HAS_SKILL edges.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Profile returned"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "CognoDB unavailable",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<UserProfileResponse> getProfile(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(userService.getProfile(principal.id()));
    }

    @PostMapping("/skills/{skillId}")
    @Operation(summary = "Add a skill to the signed-in user",
            description = "Creates (User)-[:HAS_SKILL]->(Skill). Idempotent.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Skill linked"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Skill not found",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<SkillResponse> addSkill(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Parameter(description = "Skill node id", example = "skill-spring-boot")
            @PathVariable String skillId) {
        return ResponseEntity.ok(userService.addSkill(principal.id(), skillId));
    }

    @DeleteMapping("/skills/{skillId}")
    @Operation(summary = "Remove a skill from the signed-in user",
            description = "Deletes the HAS_SKILL edge. The shared Skill node is left intact.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Skill unlinked"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Skill not found or not linked",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<Void> removeSkill(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String skillId) {
        userService.removeSkill(principal.id(), skillId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/target-role/{roleId}")
    @Operation(summary = "Set the signed-in user's target role",
            description = "Points (User)-[:TARGETS]->(JobRole) at the given role, replacing any previous target.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Target role set"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Role not found",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<JobRoleResponse> setTargetRole(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Parameter(description = "JobRole node id", example = "role-java-backend")
            @PathVariable String roleId) {
        return ResponseEntity.ok(userService.setTargetRole(principal.id(), roleId));
    }

    @GetMapping("/skill-gap")
    @Operation(summary = "Skill-gap analysis against the target role",
            description = """
                    Traverses (User)-[:TARGETS]->(JobRole)-[:REQUIRES]->(Skill) and subtracts the
                    user's own HAS_SKILL edges. The set difference is computed inside CognoDB;
                    the missing skills are then ordered so prerequisites come first.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Gap returned; targetRole is null if none is set"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "CognoDB unavailable",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<SkillGapResponse> getSkillGap(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(skillService.getSkillGap(principal.id()));
    }
}
