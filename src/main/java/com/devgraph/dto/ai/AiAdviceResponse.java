package com.devgraph.dto.ai;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Answer text comes from the LLM; {@code recommendedSkills} and {@code reasoning}
 * are derived directly from the CognoDB graph so they can never contain a skill
 * or prerequisite the graph does not actually hold.
 */
@Schema(name = "AiAdviceResponse")
public record AiAdviceResponse(
        @Schema(example = "Based on your current skills, I recommend learning Spring Boot next...")
        String answer,

        @Schema(description = "Graph-derived, prerequisite-ordered next skills",
                example = "[\"Spring Boot\",\"REST APIs\",\"Microservices\"]")
        List<String> recommendedSkills,

        @Schema(description = "Graph-derived justification, one line per recommendation",
                example = "[\"Spring Boot builds directly on Java\"]")
        List<String> reasoning) {
}
