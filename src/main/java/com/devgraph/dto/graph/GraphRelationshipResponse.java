package com.devgraph.dto.graph;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Visualisation-friendly edge referencing nodes by their application-level ids.
 */
@Schema(name = "GraphRelationship")
public record GraphRelationshipResponse(
        @Schema(example = "user-1") String source,
        @Schema(example = "skill-java") String target,
        @Schema(example = "HAS_SKILL") String type) {
}
