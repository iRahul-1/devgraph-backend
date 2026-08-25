package com.devgraph.dto.skill;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Shortest prerequisite chain between two skills, as discovered by a
 * variable-length graph traversal in CognoDB.
 *
 * @param steps ordered skills, starting at {@code fromSkillId} and ending at {@code toSkillId}
 */
@Schema(name = "LearningPath")
public record LearningPathResponse(
        String fromSkillId,
        String toSkillId,
        @Schema(description = "Number of PREREQUISITE_OF hops; 0 when no path exists") int length,
        List<SkillResponse> steps) {
}
