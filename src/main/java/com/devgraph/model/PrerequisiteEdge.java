package com.devgraph.model;

/**
 * One {@code (from)-[:PREREQUISITE_OF]->(to)} edge, flattened for prompt building
 * and topological ordering.
 */
public record PrerequisiteEdge(String fromSkillId, String fromSkillName,
                               String toSkillId, String toSkillName) {
}
