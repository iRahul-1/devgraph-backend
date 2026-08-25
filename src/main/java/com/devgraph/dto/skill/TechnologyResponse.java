package com.devgraph.dto.skill;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Technology")
public record TechnologyResponse(String id, String name, String description) {
}
