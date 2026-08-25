package com.devgraph.dto.role;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "JobRole")
public record JobRoleResponse(
        @Schema(example = "role-java-backend") String id,
        @Schema(example = "Java Backend Developer") String name,
        String description) {
}
