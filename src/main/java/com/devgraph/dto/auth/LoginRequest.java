package com.devgraph.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

@Schema(name = "LoginRequest")
public record LoginRequest(

        @NotBlank(message = "Email is required.")
        @Email(message = "Email must be a valid address.")
        @Schema(example = "rahul@example.com")
        String email,

        @NotBlank(message = "Password is required.")
        @Schema(example = "Password@123")
        String password) {
}
