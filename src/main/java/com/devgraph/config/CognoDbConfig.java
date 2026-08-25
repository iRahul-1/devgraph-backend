package com.devgraph.config;

import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Config;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.neo4j.driver.Logging;
import org.neo4j.driver.SessionConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * Wires the official Neo4j Java driver to CognoDB Cloud.
 *
 * <p>All connection details come from the environment; nothing is defaulted to a real
 * host or credential. Transport security is decided by the URI scheme
 * ({@code bolt+s://} for CognoDB Cloud), so encryption is deliberately not configured
 * programmatically here - doing both is a driver-level conflict.
 *
 * <p>The driver is a long-lived, thread-safe connection pool. One instance per
 * application is correct; sessions are cheap and are opened per query in the repository.
 */
@Configuration
public class CognoDbConfig {

    private static final Logger log = LoggerFactory.getLogger(CognoDbConfig.class);

    @Bean(destroyMethod = "close")
    public Driver cognoDbDriver(
            @Value("${cognodb.uri}") String uri,
            @Value("${cognodb.username}") String username,
            @Value("${cognodb.password}") String password,
            @Value("${cognodb.connection-timeout-seconds:15}") long connectionTimeoutSeconds,
            @Value("${cognodb.max-transaction-retry-seconds:15}") long maxRetrySeconds) {

        Config config = Config.builder()
                .withConnectionTimeout(connectionTimeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)
                .withMaxTransactionRetryTime(maxRetrySeconds, java.util.concurrent.TimeUnit.SECONDS)
                .withConnectionAcquisitionTimeout(connectionTimeoutSeconds * 2,
                        java.util.concurrent.TimeUnit.SECONDS)
                .withMaxConnectionLifetime(Duration.ofMinutes(30).toMillis(),
                        java.util.concurrent.TimeUnit.MILLISECONDS)
                .withLogging(Logging.slf4j())
                .build();

        // Host only - never the credentials.
        log.info("Connecting to CognoDB at {}", redactUri(uri));

        // Connectivity is intentionally not verified at startup: the application should
        // boot and serve /api/health even while the database is briefly unreachable.
        return GraphDatabase.driver(uri, AuthTokens.basic(username, password), config);
    }

    /**
     * A blank {@code cognodb.database} means "use the instance default", which is the
     * normal case for a managed CognoDB instance.
     */
    @Bean
    public SessionConfig cognoDbSessionConfig(@Value("${cognodb.database:}") String database) {
        return StringUtils.hasText(database)
                ? SessionConfig.forDatabase(database.trim())
                : SessionConfig.defaultConfig();
    }

    /** Strips any {@code user:password@} portion before the URI reaches a log file. */
    private static String redactUri(String uri) {
        int at = uri.indexOf('@');
        if (at < 0) {
            return uri;
        }
        int schemeEnd = uri.indexOf("://");
        String scheme = schemeEnd > 0 ? uri.substring(0, schemeEnd + 3) : "";
        return scheme + "****@" + uri.substring(at + 1);
    }
}
