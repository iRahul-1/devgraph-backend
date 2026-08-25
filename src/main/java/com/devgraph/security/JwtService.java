package com.devgraph.security;

import com.devgraph.model.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

/**
 * Issues and verifies the HS256 access tokens used for stateless authentication.
 *
 * <p>The signing secret is required from the environment and must be at least 256 bits.
 * That is checked at construction time, so a misconfigured deployment fails loudly at
 * startup rather than silently issuing weakly-signed tokens.
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    private static final String ISSUER = "devgraph-ai";
    private static final String CLAIM_EMAIL = "email";
    /** HS256 requires a key of at least 256 bits. */
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey signingKey;
    private final long expirationMillis;

    public JwtService(@Value("${jwt.secret:}") String secret,
                      @Value("${jwt.expiration:86400000}") long expirationMillis) {

        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException(
                    "JWT_SECRET is not set. Provide a random secret of at least "
                            + MIN_SECRET_BYTES + " characters.");
        }
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET is too short for HS256: " + keyBytes.length + " bytes provided, at least "
                            + MIN_SECRET_BYTES + " required.");
        }
        if (expirationMillis <= 0) {
            throw new IllegalStateException("JWT_EXPIRATION must be a positive number of milliseconds.");
        }

        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.expirationMillis = expirationMillis;
    }

    /**
     * Mints a token carrying the user id as the subject plus the email as a claim.
     * No authorities or personal data beyond that are embedded, so a leaked token
     * exposes as little as possible.
     */
    public String generateToken(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusMillis(expirationMillis);

        return Jwts.builder()
                .issuer(ISSUER)
                .subject(user.id())
                .claim(CLAIM_EMAIL, user.email())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();
    }

    /**
     * Verifies the signature, issuer and expiry.
     *
     * @return the principal, or empty for any token that is malformed, expired,
     *         wrongly signed or missing required claims. Callers cannot accidentally
     *         treat a rejected token as valid.
     */
    public Optional<AuthenticatedUser> parseToken(String token) {
        if (!StringUtils.hasText(token)) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(ISSUER)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String userId = claims.getSubject();
            String email = claims.get(CLAIM_EMAIL, String.class);
            if (!StringUtils.hasText(userId) || !StringUtils.hasText(email)) {
                return Optional.empty();
            }
            return Optional.of(new AuthenticatedUser(userId, email));

        } catch (JwtException | IllegalArgumentException ex) {
            // Never log the token itself.
            log.debug("Rejected JWT: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    /** Token lifetime in milliseconds, exposed for documentation and tests. */
    public long getExpirationMillis() {
        return expirationMillis;
    }
}
