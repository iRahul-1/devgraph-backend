package com.devgraph.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Simple acknowledgement payload. */
@Schema(name = "MessageResponse")
public record MessageResponse(@Schema(example = "Registration successful") String message) {
}
