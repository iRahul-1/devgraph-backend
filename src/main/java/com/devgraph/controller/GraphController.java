package com.devgraph.controller;

import com.devgraph.dto.ApiErrorResponse;
import com.devgraph.dto.graph.GraphResponse;
import com.devgraph.security.AuthenticatedUser;
import com.devgraph.service.GraphService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Graph explorer. Returns node/edge lists a visualisation library can render directly;
 * no driver object is ever serialised.
 */
@RestController
@RequestMapping("/api/graph")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Graph explorer", description = "Traversal results shaped for frontend visualisation")
public class GraphController {

    private final GraphService graphService;

    public GraphController(GraphService graphService) {
        this.graphService = graphService;
    }

    @GetMapping("/me")
    @Operation(summary = "The signed-in user's skill graph",
            description = """
                    Query G: walks HAS_SKILL, TARGETS, REQUIRES, PREREQUISITE_OF and USES up to four
                    hops from the user's node, then flattens the paths into a de-duplicated set of
                    nodes and relationships. Depth and row count are capped server-side.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Graph returned"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "CognoDB unavailable",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<GraphResponse> getMyGraph(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(graphService.getUserGraph(principal.id()));
    }

    @GetMapping("/roles/{roleId}/skill-tree")
    @Operation(summary = "The multi-hop skill tree for a role",
            description = """
                    Query C: (JobRole)-[:REQUIRES]->(Skill)-[:PREREQUISITE_OF*1..3]->(Skill).
                    Lets a user explore a career path before committing to it as their target.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Graph returned"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Role not found",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<GraphResponse> getRoleSkillTree(
            @Parameter(description = "JobRole node id", example = "role-java-backend")
            @PathVariable String roleId) {
        return ResponseEntity.ok(graphService.getRoleSkillTree(roleId));
    }
}
