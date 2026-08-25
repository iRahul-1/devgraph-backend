package com.devgraph.controller;

import com.devgraph.dto.ApiErrorResponse;
import com.devgraph.dto.ai.AiAdviceRequest;
import com.devgraph.dto.ai.AiAdviceResponse;
import com.devgraph.security.AuthenticatedUser;
import com.devgraph.service.AiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The graph-grounded AI assistant.
 *
 * <p>The request body carries only the question. The user whose graph is retrieved comes
 * from the verified JWT, so a caller cannot ask for advice "as" somebody else by putting a
 * different id in the payload.
 */
@RestController
@RequestMapping("/api/ai")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "AI assistant", description = "Career advice grounded in the user's CognoDB graph")
public class AiController {

    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    @PostMapping("/advice")
    @Operation(summary = "Ask the AI assistant a career question",
            description = """
                    Retrieves the user's skills, target role, required skills, gap, prerequisite
                    edges, technologies and resources from CognoDB with a fixed set of parameterised
                    queries, builds a prompt from that context and calls the chat model.

                    The model never sees or emits Cypher. recommendedSkills and reasoning are derived
                    from the graph rather than generated, so they cannot reference a skill the graph
                    does not contain.

                    Without an OPENAI_API_KEY the endpoint still responds, using a deterministic
                    answer computed from the graph.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Advice returned"),
            @ApiResponse(responseCode = "400", description = "Question missing or longer than 1000 characters",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "CognoDB or the chat model is unavailable",
                    content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<AiAdviceResponse> getAdvice(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody AiAdviceRequest request) {
        return ResponseEntity.ok(aiService.getAdvice(principal.id(), request));
    }
}
