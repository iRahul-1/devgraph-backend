package com.devgraph.model;

import java.util.List;

/**
 * A de-duplicated set of nodes and edges produced by flattening one or more Cypher
 * paths. This is the layer boundary for graph traversals: the repository turns driver
 * {@code Path} objects into this neutral shape, and nothing above the repository ever
 * sees a {@code org.neo4j.driver} type.
 */
public record GraphSnapshot(List<GraphNodeView> nodes, List<GraphEdgeView> edges) {

    public static GraphSnapshot empty() {
        return new GraphSnapshot(List.of(), List.of());
    }

    /**
     * @param id    the node's application-level {@code id} property
     * @param label human-readable caption
     * @param type  the node's primary graph label, e.g. {@code Skill}
     */
    public record GraphNodeView(String id, String label, String type) {
    }

    /**
     * @param source application-level id of the start node
     * @param target application-level id of the end node
     * @param type   the relationship type, e.g. {@code HAS_SKILL}
     */
    public record GraphEdgeView(String source, String target, String type) {
    }
}
