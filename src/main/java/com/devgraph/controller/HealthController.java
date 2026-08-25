package com.devgraph.controller;

import com.devgraph.repository.CognoDbRepository;
import com.devgraph.service.AiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Public health probes.
 *
 * <p>{@code /api/health} is a pure liveness check and never touches the database, so a
 * database outage cannot make the container look dead to an orchestrator.
 * {@code /api/health/db} is the readiness check that actually round-trips to CognoDB.
 *
 * <p>Neither response contains a URI, a username or any other configuration detail -
 * only booleans.
 */
@RestController
@RequestMapping("/api/health")
@Tag(name = "Health", description = "Liveness and CognoDB connectivity probes")
public class HealthController {

    private final CognoDbRepository repository;
    private final AiService aiService;

    public HealthController(CognoDbRepository repository, AiService aiService) {
        this.repository = repository;
        this.aiService = aiService;
    }

    @GetMapping
    @Operation(summary = "Liveness check",
            description = "Always returns UP if the application is serving traffic. Does not query CognoDB.")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    @GetMapping("/db")
    @Operation(summary = "CognoDB connectivity check",
            description = "Runs a trivial Cypher statement. Returns 503 when the graph database "
                    + "cannot be reached. Exposes no connection details.")
    public ResponseEntity<Map<String, Object>> databaseHealth() {
        boolean reachable = repository.isReachable();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", reachable ? "UP" : "DOWN");
        body.put("graphDatabase", reachable ? "REACHABLE" : "UNREACHABLE");
        body.put("aiAssistant", aiService.isChatModelConfigured() ? "CONFIGURED" : "NOT_CONFIGURED");

        return ResponseEntity
                .status(reachable ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(body);
    }
}
