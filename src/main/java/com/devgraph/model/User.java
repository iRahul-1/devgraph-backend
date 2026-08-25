package com.devgraph.model;

import java.time.Instant;

/**
 * {@code (:User)} node.
 *
 * <p>{@code passwordHash} is a BCrypt hash. It stays inside the service layer and
 * is never mapped onto a DTO.
 */
public record User(
        String id,
        String name,
        String email,
        String passwordHash,
        Instant createdAt) {

    /** Copy without the credential, for safe passing around after authentication. */
    public User withoutCredentials() {
        return new User(id, name, email, null, createdAt);
    }
}
