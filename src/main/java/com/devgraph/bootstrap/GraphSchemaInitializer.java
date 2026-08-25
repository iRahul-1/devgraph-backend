package com.devgraph.bootstrap;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.SessionConfig;
import org.neo4j.driver.exceptions.ClientException;
import org.neo4j.driver.exceptions.DatabaseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Best-effort creation of uniqueness constraints on startup.
 *
 * <p>These matter for correctness, not just speed. {@code User.email} is checked in
 * {@link com.devgraph.service.AuthService} before a node is created, but that check and the
 * write are two round trips - two simultaneous registrations with the same address could
 * both pass it. A uniqueness constraint closes that window at the database level.
 *
 * <p>Constraint DDL is the one place where openCypher implementations diverge most, so every
 * statement is attempted independently and a rejection is logged rather than propagated. An
 * instance that does not support constraints still runs correctly; it just relies on the
 * application-level check alone, and this is called out in the README as a known limitation.
 *
 * <p>Runs before {@link SeedDataRunner} so seeded data is written against the constraints.
 * Set {@code SCHEMA_INIT_ENABLED=false} to skip it entirely.
 */
@Component
@ConditionalOnProperty(name = "devgraph.schema.init-enabled", havingValue = "true",
        matchIfMissing = true)
@Order(0)
public class GraphSchemaInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(GraphSchemaInitializer.class);

    /** Uniqueness on every business id, plus the login identifier. */
    private static final List<String> CONSTRAINTS = List.of(
            "CREATE CONSTRAINT user_id_unique IF NOT EXISTS FOR (u:User) REQUIRE u.id IS UNIQUE",
            "CREATE CONSTRAINT user_email_unique IF NOT EXISTS FOR (u:User) REQUIRE u.email IS UNIQUE",
            "CREATE CONSTRAINT skill_id_unique IF NOT EXISTS FOR (s:Skill) REQUIRE s.id IS UNIQUE",
            "CREATE CONSTRAINT job_role_id_unique IF NOT EXISTS FOR (r:JobRole) REQUIRE r.id IS UNIQUE",
            "CREATE CONSTRAINT technology_id_unique IF NOT EXISTS FOR (t:Technology) REQUIRE t.id IS UNIQUE",
            "CREATE CONSTRAINT resource_id_unique IF NOT EXISTS FOR (r:Resource) REQUIRE r.id IS UNIQUE",
            "CREATE CONSTRAINT project_id_unique IF NOT EXISTS FOR (p:Project) REQUIRE p.id IS UNIQUE",
            "CREATE CONSTRAINT company_id_unique IF NOT EXISTS FOR (c:Company) REQUIRE c.id IS UNIQUE");

    private final Driver driver;
    private final SessionConfig sessionConfig;

    public GraphSchemaInitializer(Driver driver, SessionConfig sessionConfig) {
        this.driver = driver;
        this.sessionConfig = sessionConfig;
    }

    @Override
    public void run(ApplicationArguments args) {
        // One cheap probe before doing anything else. Without it, an unreachable database
        // would make every statement below exhaust the driver's transaction-retry budget in
        // turn, turning a missing database into a multi-minute startup hang.
        try {
            driver.verifyConnectivity();
        } catch (RuntimeException ex) {
            log.warn("Skipping schema initialisation - CognoDB was not reachable at startup. "
                    + "The application will still start and serve /api/health.");
            return;
        }

        int applied = 0;
        int rejected = 0;

        try (Session session = driver.session(sessionConfig)) {
            for (String constraint : CONSTRAINTS) {
                try {
                    session.executeWrite(tx -> tx.run(constraint).consume());
                    applied++;
                } catch (ClientException | DatabaseException ex) {
                    // The instance understood the statement and refused it - most likely it
                    // does not support constraint DDL. Worth trying the rest.
                    rejected++;
                    log.debug("Constraint not applied: {} ({})", constraint, ex.getMessage());
                }
            }
        } catch (RuntimeException ex) {
            // Anything else is a connectivity or session problem; retrying the remaining
            // statements would only repeat the same wait.
            log.warn("Schema initialisation stopped after {} constraint(s): {}",
                    applied, ex.getMessage());
            return;
        }

        if (rejected == 0) {
            log.info("Graph constraints verified ({} in place).", applied);
        } else {
            log.warn("Graph constraints: {} applied, {} not supported or rejected by this "
                    + "instance. Uniqueness then relies on the application-level check in "
                    + "AuthService. Enable DEBUG logging for this class to see the details.",
                    applied, rejected);
        }
    }
}
