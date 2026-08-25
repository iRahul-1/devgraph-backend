package com.devgraph.dto.skill;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Resource")
public record ResourceResponse(
        String id,
        @Schema(example = "Spring Boot Reference Documentation") String title,
        @Schema(example = "https://docs.spring.io/spring-boot/index.html") String url,
        @Schema(example = "DOCUMENTATION") String type) {
}
