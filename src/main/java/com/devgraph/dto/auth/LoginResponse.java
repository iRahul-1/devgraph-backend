package com.devgraph.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "LoginResponse")
public record LoginResponse(
        @Schema(description = "Bearer token to send in the Authorization header") String token,
        UserSummaryResponse user) {
}
