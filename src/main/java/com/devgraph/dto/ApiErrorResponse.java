package com.devgraph.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Map;

/**
 * Uniform error envelope for every failure returned by the API.
 *
 * @param error   stable machine-readable code, e.g. {@code DATABASE_UNAVAILABLE}
 * @param message human-readable, safe-to-display description
 * @param details optional field-level validation errors
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(name = "ApiError", description = "Standard error envelope")
public record ApiErrorResponse(
        @Schema(example = "DATABASE_UNAVAILABLE") String error,
        @Schema(example = "The graph database is temporarily unavailable.") String message,
        Map<String, String> details,
        Instant timestamp) {

    public static ApiErrorResponse of(String error, String message) {
        return new ApiErrorResponse(error, message, null, Instant.now());
    }

    public static ApiErrorResponse of(String error, String message, Map<String, String> details) {
        return new ApiErrorResponse(error, message, details, Instant.now());
    }
}
