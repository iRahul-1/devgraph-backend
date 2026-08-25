package com.devgraph;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

/**
 * DevGraph AI - an AI-assisted developer career and learning-path API backed by CognoDB.
 *
 * <p>{@link UserDetailsServiceAutoConfiguration} is excluded deliberately. Without it,
 * Spring Boot would create an in-memory user with a random password and print that
 * password on every start. Authentication here is entirely JWT-based
 * ({@link com.devgraph.security.JwtAuthenticationFilter}), with form login and HTTP Basic
 * both disabled, so that default account is unreachable - but leaving a credential lying
 * around and logging it is still worth avoiding.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class DevGraphApplication {

    public static void main(String[] args) {
        SpringApplication.run(DevGraphApplication.class, args);
    }
}
