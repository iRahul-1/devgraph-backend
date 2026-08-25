package com.devgraph.service;

import com.devgraph.dto.auth.LoginRequest;
import com.devgraph.dto.auth.LoginResponse;
import com.devgraph.dto.auth.RegisterRequest;
import com.devgraph.exception.ConflictException;
import com.devgraph.exception.UnauthorizedException;
import com.devgraph.model.User;
import com.devgraph.repository.CognoDbRepository;
import com.devgraph.security.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Registration and login behaviour.
 *
 * <p>A real {@link BCryptPasswordEncoder} is used rather than a mock, so the tests actually
 * exercise hashing and verification instead of asserting against a stub.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceTest {

    private static final String EMAIL = "rahul@example.com";
    private static final String PASSWORD = "Password@123";

    @Mock
    private CognoDbRepository repository;

    @Mock
    private JwtService jwtService;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private AuthService authService() {
        return new AuthService(repository, passwordEncoder, jwtService);
    }

    private User existingUser() {
        return new User("user-1", "Rahul Kewat", EMAIL,
                passwordEncoder.encode(PASSWORD), Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Nested
    @DisplayName("register")
    class Register {

        @Test
        @DisplayName("creates the user with a BCrypt hash and never stores the plaintext")
        void registersSuccessfully() {
            when(repository.findUserByEmail(EMAIL)).thenReturn(Optional.empty());
            when(repository.createUser(any(User.class))).thenAnswer(call -> call.getArgument(0));

            authService().register(new RegisterRequest("Rahul Kewat", EMAIL, PASSWORD));

            ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
            verify(repository).createUser(captor.capture());
            User saved = captor.getValue();

            assertThat(saved.id()).startsWith("user-");
            assertThat(saved.name()).isEqualTo("Rahul Kewat");
            assertThat(saved.email()).isEqualTo(EMAIL);
            assertThat(saved.createdAt()).isNotNull();

            assertThat(saved.passwordHash())
                    .as("password must be hashed, not stored as given")
                    .isNotEqualTo(PASSWORD)
                    .startsWith("$2");
            assertThat(passwordEncoder.matches(PASSWORD, saved.passwordHash()))
                    .as("the stored hash must verify against the original password")
                    .isTrue();
        }

        @Test
        @DisplayName("normalises the email so casing and whitespace cannot create duplicates")
        void normalisesEmail() {
            when(repository.findUserByEmail(EMAIL)).thenReturn(Optional.empty());
            when(repository.createUser(any(User.class))).thenAnswer(call -> call.getArgument(0));

            authService().register(new RegisterRequest("  Rahul Kewat  ", "  RAHUL@Example.COM ", PASSWORD));

            ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
            verify(repository).createUser(captor.capture());
            assertThat(captor.getValue().email()).isEqualTo(EMAIL);
            assertThat(captor.getValue().name()).isEqualTo("Rahul Kewat");
        }

        @Test
        @DisplayName("rejects a duplicate email with 409 and writes nothing")
        void rejectsDuplicateEmail() {
            when(repository.findUserByEmail(EMAIL)).thenReturn(Optional.of(existingUser()));

            AuthService service = authService();
            RegisterRequest request = new RegisterRequest("Rahul Kewat", EMAIL, PASSWORD);

            assertThatThrownBy(() -> service.register(request))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("already exists");

            verify(repository, never()).createUser(any());
        }
    }

    @Nested
    @DisplayName("login")
    class Login {

        @Test
        @DisplayName("returns a token and the user summary for correct credentials")
        void loginsSuccessfully() {
            when(repository.findUserByEmail(EMAIL)).thenReturn(Optional.of(existingUser()));
            when(jwtService.generateToken(any(User.class))).thenReturn("signed.jwt.token");

            LoginResponse response = authService().login(new LoginRequest(EMAIL, PASSWORD));

            assertThat(response.token()).isEqualTo("signed.jwt.token");
            assertThat(response.user().id()).isEqualTo("user-1");
            assertThat(response.user().name()).isEqualTo("Rahul Kewat");
            assertThat(response.user().email()).isEqualTo(EMAIL);
        }

        @Test
        @DisplayName("rejects a wrong password and issues no token")
        void rejectsInvalidPassword() {
            when(repository.findUserByEmail(EMAIL)).thenReturn(Optional.of(existingUser()));

            AuthService service = authService();
            LoginRequest request = new LoginRequest(EMAIL, "WrongPassword@1");

            assertThatThrownBy(() -> service.login(request))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessage("Invalid email or password.");

            verify(jwtService, never()).generateToken(any());
        }

        @Test
        @DisplayName("gives an unknown email the same message as a wrong password, to avoid enumeration")
        void rejectsUnknownEmailIndistinguishably() {
            when(repository.findUserByEmail(anyString())).thenReturn(Optional.empty());

            AuthService service = authService();
            LoginRequest unknown = new LoginRequest("nobody@example.com", PASSWORD);

            assertThatThrownBy(() -> service.login(unknown))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessage("Invalid email or password.");

            verify(jwtService, never()).generateToken(any());
        }

        @Test
        @DisplayName("accepts a differently-cased email")
        void loginIsCaseInsensitive() {
            when(repository.findUserByEmail(EMAIL)).thenReturn(Optional.of(existingUser()));
            when(jwtService.generateToken(any(User.class))).thenReturn("signed.jwt.token");

            LoginResponse response = authService().login(new LoginRequest("RAHUL@EXAMPLE.COM", PASSWORD));

            assertThat(response.token()).isEqualTo("signed.jwt.token");
        }

        @Test
        @DisplayName("never returns the password hash to the caller")
        void doesNotLeakPasswordHash() {
            when(repository.findUserByEmail(EMAIL)).thenReturn(Optional.of(existingUser()));
            when(jwtService.generateToken(any(User.class))).thenReturn("signed.jwt.token");

            LoginResponse response = authService().login(new LoginRequest(EMAIL, PASSWORD));

            // UserSummaryResponse exposes exactly id, name and email - no credential field.
            assertThat(response.user().toString()).doesNotContain("$2");
        }
    }
}
