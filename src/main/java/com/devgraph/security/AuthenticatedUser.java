package com.devgraph.security;

import java.security.Principal;

/**
 * The authenticated principal, built purely from verified JWT claims.
 *
 * <p>Controllers receive this via {@code @AuthenticationPrincipal}, which is what lets
 * every endpoint derive the acting user from the token instead of trusting an id sent
 * in a request body or path.
 */
public record AuthenticatedUser(String id, String email) implements Principal {

    @Override
    public String getName() {
        return email;
    }
}
