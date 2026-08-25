package com.devgraph.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;

/** Minimal, non-sensitive projection of a user. Never exposes the password hash. */
@Schema(name = "UserSummary")
public record UserSummaryResponse(String id, String name, String email) {
}
