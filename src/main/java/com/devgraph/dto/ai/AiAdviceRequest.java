package com.devgraph.dto.ai;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The user id is never accepted from the body; it is always taken from the JWT.
 */
@Schema(name = "AiAdviceRequest")
public record AiAdviceRequest(

        @NotBlank(message = "Question is required.")
        @Size(max = 1000, message = "Question must be at most 1000 characters.")
        @Schema(example = "I know Java and SQL. What should I learn next?")
        String question) {
}
