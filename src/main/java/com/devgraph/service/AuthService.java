package com.devgraph.service;

import com.devgraph.dto.auth.LoginRequest;
import com.devgraph.dto.auth.LoginResponse;
import com.devgraph.dto.auth.RegisterRequest;
import com.devgraph.exception.ConflictException;
import com.devgraph.exception.UnauthorizedException;
import com.devgraph.mapper.DtoMapper;
import com.devgraph.model.User;
import com.devgraph.repository.CognoDbRepository;
import com.devgraph.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Registration and login.
 *
 * <p>Passwords are only ever handled here, and only as a BCrypt hash once stored - the
 * plaintext never leaves this class and is never written to the graph or to a log.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final CognoDbRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(CognoDbRepository repository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /**
     * Creates a {@code (:User)} node with a BCrypt password hash.
     *
     * @throws ConflictException if the email is already registered
     */
    public void register(RegisterRequest request) {
        String email = normaliseEmail(request.email());

        if (repository.findUserByEmail(email).isPresent()) {
            throw new ConflictException("An account with this email already exists.");
        }

        User user = new User(
                "user-" + UUID.randomUUID(),
                request.name().trim(),
                email,
                passwordEncoder.encode(request.password()),
                Instant.now());

        repository.createUser(user);
        log.info("Registered new user {}", user.id());
    }

    /**
     * Verifies the credentials and issues a JWT.
     *
     * <p>An unknown email and a wrong password produce the same message on purpose, so the
     * endpoint cannot be used to enumerate which addresses have accounts. The hash is still
     * compared in the unknown-email case to keep the response time from revealing the
     * difference.
     *
     * @throws UnauthorizedException if the credentials do not match
     */
    public LoginResponse login(LoginRequest request) {
        String email = normaliseEmail(request.email());
        Optional<User> found = repository.findUserByEmail(email);

        if (found.isEmpty()) {
            passwordEncoder.matches(request.password(), DUMMY_HASH);
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }

        User user = found.get();
        if (!passwordEncoder.matches(request.password(), user.passwordHash())) {
            log.debug("Failed login attempt for user {}", user.id());
            throw new UnauthorizedException(INVALID_CREDENTIALS);
        }

        String token = jwtService.generateToken(user);
        return new LoginResponse(token, DtoMapper.toUserSummary(user.withoutCredentials()));
    }

    private static String normaliseEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static final String INVALID_CREDENTIALS = "Invalid email or password.";

    /**
     * A real BCrypt hash of a value nobody can supply, used purely to equalise the cost of
     * the unknown-email branch. Never matches any user input.
     */
    private static final String DUMMY_HASH =
            "$2a$10$7EqJtq98hPqEX7fNZaFWoOa8Rn5H0e1kdG.6vQ4A2gYQKcS0ZlH8u";
}
