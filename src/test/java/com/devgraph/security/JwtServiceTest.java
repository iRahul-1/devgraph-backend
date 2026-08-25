package com.devgraph.security;

import com.devgraph.model.User;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Token issuance and, more importantly, the cases that must be rejected. */
class JwtServiceTest {

    private static final String SECRET =
            "unit-test-secret-that-is-long-enough-for-hs256-0123456789";
    private static final long ONE_HOUR = 3_600_000L;

    private static final User USER =
            new User("user-1", "Rahul Kewat", "rahul@example.com", "hash",
                    Instant.parse("2026-01-01T00:00:00Z"));

    @Test
    @DisplayName("issues a token whose subject and email claim round-trip")
    void generatesAndParsesToken() {
        JwtService service = new JwtService(SECRET, ONE_HOUR);

        String token = service.generateToken(USER);

        assertThat(token).isNotBlank();
        // header.payload.signature
        assertThat(token.split("\\.")).hasSize(3);

        Optional<AuthenticatedUser> principal = service.parseToken(token);
        assertThat(principal).isPresent();
        assertThat(principal.get().id()).isEqualTo("user-1");
        assertThat(principal.get().email()).isEqualTo("rahul@example.com");
    }

    @Test
    @DisplayName("does not embed the password hash in the token")
    void tokenCarriesNoCredential() {
        String token = new JwtService(SECRET, ONE_HOUR).generateToken(USER);

        // The payload is only base64-encoded, so anything put in a claim is readable.
        String payload = new String(java.util.Base64.getUrlDecoder()
                .decode(token.split("\\.")[1]));

        assertThat(payload).contains("user-1", "rahul@example.com");
        assertThat(payload).doesNotContain("hash");
    }

    @Test
    @DisplayName("rejects a token signed with a different secret")
    void rejectsTokenSignedWithAnotherKey() {
        String foreignToken = new JwtService(
                "a-completely-different-secret-also-long-enough-987654321", ONE_HOUR)
                .generateToken(USER);

        assertThat(new JwtService(SECRET, ONE_HOUR).parseToken(foreignToken)).isEmpty();
    }

    @Test
    @DisplayName("rejects an expired token")
    void rejectsExpiredToken() {
        // Built by hand with an expiry firmly in the past. Asking the service for a
        // very short-lived token would race the clock and make this test flaky.
        Instant expiredAt = Instant.now().minusSeconds(600);
        String expiredToken = Jwts.builder()
                .issuer("devgraph-ai")
                .subject(USER.id())
                .claim("email", USER.email())
                .issuedAt(Date.from(expiredAt.minusSeconds(60)))
                .expiration(Date.from(expiredAt))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(new JwtService(SECRET, ONE_HOUR).parseToken(expiredToken)).isEmpty();
    }

    @Test
    @DisplayName("rejects a well-signed token issued by someone else")
    void rejectsForeignIssuer() {
        String wrongIssuer = Jwts.builder()
                .issuer("some-other-service")
                .subject(USER.id())
                .claim("email", USER.email())
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(new JwtService(SECRET, ONE_HOUR).parseToken(wrongIssuer)).isEmpty();
    }

    @Test
    @DisplayName("rejects a valid signature that is missing the email claim")
    void rejectsTokenWithoutEmailClaim() {
        String noEmail = Jwts.builder()
                .issuer("devgraph-ai")
                .subject(USER.id())
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(new JwtService(SECRET, ONE_HOUR).parseToken(noEmail)).isEmpty();
    }

    @Test
    @DisplayName("rejects a tampered payload")
    void rejectsTamperedToken() {
        JwtService service = new JwtService(SECRET, ONE_HOUR);
        String token = service.generateToken(USER);

        String[] parts = token.split("\\.");
        String tampered = parts[0] + "." + parts[1] + "x." + parts[2];

        assertThat(service.parseToken(tampered)).isEmpty();
    }

    @Test
    @DisplayName("rejects malformed and empty input instead of throwing")
    void rejectsGarbage() {
        JwtService service = new JwtService(SECRET, ONE_HOUR);

        assertThat(service.parseToken("not-a-jwt")).isEmpty();
        assertThat(service.parseToken("")).isEmpty();
        assertThat(service.parseToken(null)).isEmpty();
    }

    @Test
    @DisplayName("refuses to start with a missing secret")
    void rejectsMissingSecret() {
        assertThatThrownBy(() -> new JwtService("", ONE_HOUR))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET is not set");
    }

    @Test
    @DisplayName("refuses to start with a secret shorter than 256 bits")
    void rejectsShortSecret() {
        assertThatThrownBy(() -> new JwtService("too-short", ONE_HOUR))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("too short");
    }

    @Test
    @DisplayName("refuses a non-positive expiration")
    void rejectsNonPositiveExpiration() {
        assertThatThrownBy(() -> new JwtService(SECRET, 0L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_EXPIRATION");
    }
}
