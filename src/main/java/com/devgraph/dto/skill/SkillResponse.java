package com.devgraph.dto.skill;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Skill")
public record SkillResponse(
        @Schema(example = "skill-spring-boot") String id,
        @Schema(example = "Spring Boot") String name,
        @Schema(example = "Framework") String category,
        String description) {
}
