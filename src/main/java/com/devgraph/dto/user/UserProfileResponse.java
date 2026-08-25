package com.devgraph.dto.user;

import com.devgraph.dto.role.JobRoleResponse;
import com.devgraph.dto.skill.SkillResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
@Schema(name = "UserProfile")
public record UserProfileResponse(
        String id,
        String name,
        String email,
        @Schema(description = "Null until the user picks a target role")
        JobRoleResponse targetRole,
        List<SkillResponse> skills) {
}
