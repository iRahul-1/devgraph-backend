package com.devgraph.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Result of the skill-gap traversal: what the role requires minus what the user has.
 * The set difference is computed inside CognoDB, not in application code.
 */
@Schema(name = "SkillGap")
public record SkillGapResponse(
        @Schema(example = "Java Backend Developer") String targetRole,
        @Schema(example = "[\"Java\",\"SQL\",\"Git\"]") List<String> currentSkills,
        @Schema(example = "[\"Spring Boot\",\"REST APIs\",\"Microservices\"]") List<String> missingSkills) {
}
