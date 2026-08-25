package com.devgraph.controller;

import com.devgraph.dto.ApiErrorResponse;
import com.devgraph.dto.skill.LearningPathResponse;
import com.devgraph.dto.skill.ResourceResponse;
import com.devgraph.dto.skill.SkillDetailResponse;
import com.devgraph.dto.skill.SkillResponse;
import com.devgraph.dto.skill.TechnologyResponse;
import com.devgraph.service.SkillService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The skill and technology graph: the catalogue, one-hop neighbourhoods, and
 * multi-hop learning paths between two skills.
 */
@RestController
@RequestMapping("/api/skills")
@SecurityRequirement(name = "bearerAuth")
@Validated
@Tag(name = "Skills", description = "Skill catalogue, technologies, resources and learning paths")
public class SkillController {

    private final SkillService skillService;

    public SkillController(SkillService skillService) {
        this.skillService = skillService;
    }

    @GetMapping
    @Operation(summary = "List all skills in the graph")
    public ResponseEntity<List<SkillResponse>> getAllSkills() {
        return ResponseEntity.ok(skillService.getAllSkills());
    }

    @GetMapping("/learning-path")
    @Operation(summary = "Shortest learning path between two skills",
            description = """
                    Query D: traverses PREREQUISITE_OF up to five hops and returns the shortest
                    chain, e.g. Java -> Spring Boot -> REST APIs -> Microservices. An empty
                    steps list means the two skills are not connected within that depth.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Path returned, possibly empty"),
            @ApiResponse(responseCode = "400", description = "from and to are the same skill",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "One of the skills does not exist",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<LearningPathResponse> getLearningPath(
            @Parameter(description = "Start skill id", example = "skill-java")
            @RequestParam @NotBlank String from,
            @Parameter(description = "Destination skill id", example = "skill-microservices")
            @RequestParam @NotBlank String to) {
        return ResponseEntity.ok(skillService.getLearningPath(from, to));
    }

    @GetMapping("/{skillId}")
    @Operation(summary = "Get one skill with its graph neighbourhood",
            description = "Prerequisites, unlocked skills, technologies it USES and resources that TEACH it.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Skill returned"),
            @ApiResponse(responseCode = "404", description = "Skill not found",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<SkillDetailResponse> getSkill(
            @Parameter(description = "Skill node id", example = "skill-spring-boot")
            @PathVariable String skillId) {
        return ResponseEntity.ok(skillService.getSkillDetail(skillId));
    }

    @GetMapping("/{skillId}/technologies")
    @Operation(summary = "Technologies a skill is practised through",
            description = "Query E: (Skill)-[:USES]->(Technology).")
    public ResponseEntity<List<TechnologyResponse>> getTechnologies(@PathVariable String skillId) {
        return ResponseEntity.ok(skillService.getSkillTechnologies(skillId));
    }

    @GetMapping("/{skillId}/resources")
    @Operation(summary = "Learning resources for a skill",
            description = "Query F: (Resource)-[:TEACHES]->(Skill).")
    public ResponseEntity<List<ResourceResponse>> getResources(@PathVariable String skillId) {
        return ResponseEntity.ok(skillService.getSkillResources(skillId));
    }
}
