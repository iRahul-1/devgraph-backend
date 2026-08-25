package com.devgraph.bootstrap;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.SessionConfig;
import org.neo4j.driver.summary.SummaryCounters;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.FileCopyUtils;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Loads {@code seed.cypher} on startup, but only when explicitly asked to.
 *
 * <p>The bean does not exist unless {@code SEED_DATA_ENABLED=true}, so the default path
 * costs nothing and there is no chance of an accidental write on a normal boot.
 *
 * <p>Two properties make this safe to run against a live instance:
 * <ul>
 *   <li><b>Idempotent.</b> Every statement in the script is a MERGE, so re-running converges
 *       on the same graph rather than duplicating nodes.</li>
 *   <li><b>Non-destructive.</b> Nothing is deleted. Users registered through the API, and
 *       the HAS_SKILL and TARGETS edges they own, are untouched.</li>
 * </ul>
 *
 * <p>A seeding failure is logged and swallowed. Refusing to start a healthy application
 * because an optional data-load step failed would be the wrong trade-off, and the reference
 * data can be loaded again by restarting with the flag set.
 */
@Component
@ConditionalOnProperty(name = "devgraph.seed.enabled", havingValue = "true")
@Order(1)
public class SeedDataRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedDataRunner.class);

    private static final String SEED_SCRIPT = "seed.cypher";

    private final Driver driver;
    private final SessionConfig sessionConfig;

    public SeedDataRunner(Driver driver, SessionConfig sessionConfig) {
        this.driver = driver;
        this.sessionConfig = sessionConfig;
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("SEED_DATA_ENABLED=true - loading reference data from {}", SEED_SCRIPT);

        List<String> statements;
        try {
            statements = CypherScriptParser.parse(readScript());
        } catch (IOException ex) {
            log.error("Could not read {} from the classpath. Seeding skipped.", SEED_SCRIPT, ex);
            return;
        }

        if (statements.isEmpty()) {
            log.warn("{} contained no executable statements. Seeding skipped.", SEED_SCRIPT);
            return;
        }

        int nodesCreated = 0;
        int relationshipsCreated = 0;
        int propertiesSet = 0;
        int executed = 0;

        try (Session session = driver.session(sessionConfig)) {
            for (String statement : statements) {
                // One transaction per statement: a later failure cannot roll back
                // reference data that was already loaded correctly.
                SummaryCounters counters = session.executeWrite(
                        tx -> tx.run(statement).consume().counters());

                nodesCreated += counters.nodesCreated();
                relationshipsCreated += counters.relationshipsCreated();
                propertiesSet += counters.propertiesSet();
                executed++;
            }
        } catch (RuntimeException ex) {
            log.error("Seeding failed after {}/{} statements. The application will continue "
                    + "to start; fix the cause and restart with SEED_DATA_ENABLED=true to retry.",
                    executed, statements.size(), ex);
            return;
        }

        log.info("Seeding complete: {} statements, {} nodes created, {} relationships created, "
                        + "{} properties set. Existing data was preserved (MERGE only).",
                executed, nodesCreated, relationshipsCreated, propertiesSet);
    }

    private String readScript() throws IOException {
        ClassPathResource resource = new ClassPathResource(SEED_SCRIPT);
        try (InputStreamReader reader =
                     new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8)) {
            return FileCopyUtils.copyToString(reader);
        }
    }
}
