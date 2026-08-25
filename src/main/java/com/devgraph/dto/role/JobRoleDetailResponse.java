package com.devgraph.dto.role;

import com.devgraph.dto.skill.SkillResponse;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(name = "JobRoleDetail")
public record JobRoleDetailResponse(
        String id,
        String name,
        String description,
        List<SkillResponse> requiredSkills,
        @Schema(description = "Companies that hire for this role")
        List<String> hiringCompanies) {
}
