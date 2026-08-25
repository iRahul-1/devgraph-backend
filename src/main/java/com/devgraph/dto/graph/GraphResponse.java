package com.devgraph.dto.graph;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** A de-duplicated node/edge list ready for a force-directed frontend renderer. */
@Schema(name = "Graph")
public record GraphResponse(
        List<GraphNodeResponse> nodes,
        List<GraphRelationshipResponse> relationships) {

    public static GraphResponse empty() {
        return new GraphResponse(List.of(), List.of());
    }
}
