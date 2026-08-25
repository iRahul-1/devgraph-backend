package com.devgraph.dto.graph;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Visualisation-friendly node. Deliberately a flat DTO: raw driver
 * {@code org.neo4j.driver.types.Node} objects are never serialised to clients.
 *
 * @param id    the application-level {@code id} property, not an internal database id
 * @param label human-readable caption for the node
 * @param type  the node's primary graph label, e.g. {@code Skill}
 */
@Schema(name = "GraphNode")
public record GraphNodeResponse(
        @Schema(example = "skill-java") String id,
        @Schema(example = "Java") String label,
        @Schema(example = "Skill") String type) {
}
