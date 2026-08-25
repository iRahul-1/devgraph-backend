package com.devgraph.dto.skill;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** A skill plus everything the graph knows about it, one hop out. */
@Schema(name = "SkillDetail")
public record SkillDetailResponse(
        String id,
        String name,
        String category,
        String description,
        @Schema(description = "Skills that should be learned before this one")
        List<SkillResponse> prerequisites,
        @Schema(description = "Skills unlocked by this one")
        List<SkillResponse> unlocks,
        List<TechnologyResponse> technologies,
        List<ResourceResponse> resources) {
}
