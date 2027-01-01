package com.company.ecommerce.user.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ConflictException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.user.config.AuthProperties;
import com.company.ecommerce.user.config.JwtProperties;
import com.company.ecommerce.user.dto.request.LoginRequest;
import com.company.ecommerce.user.dto.request.RegisterRequest;
import com.company.ecommerce.user.dto.response.TokenResponse;
import com.company.ecommerce.user.entity.RefreshToken;
import com.company.ecommerce.user.entity.Role;
import com.company.ecommerce.user.entity.User;
import com.company.ecommerce.user.entity.UserStatus;
import com.company.ecommerce.user.mapper.UserMapper;
import com.company.ecommerce.user.repository.PasswordResetTokenRepository;
import com.company.ecommerce.user.repository.RefreshTokenRepository;
import com.company.ecommerce.user.repository.RoleRepository;
import com.company.ecommerce.user.repository.UserRepository;
import com.company.ecommerce.user.security.JwtTokenService;
import com.company.ecommerce.user.security.LoginAttemptLimiter;
import com.company.ecommerce.user.security.RevokedTokenStore;
import com.company.ecommerce.user.security.TokenHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock UserRepository users;
    @Mock RoleRepository roles;
    @Mock RefreshTokenRepository refreshTokens;
    @Mock PasswordResetTokenRepository resetTokens;
    @Mock JwtTokenService jwtTokenService;
    @Mock LoginAttemptLimiter limiter;
    @Mock RevokedTokenStore revokedTokens;
    @Mock UserEventPublisher events;
    @Mock UserMapper mapper;

    // Low cost keeps the test fast; production uses cost 12.
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    private AuthService service;

    @BeforeEach
    void setUp() {
        JwtProperties jwtProperties = new JwtProperties();
        service = new AuthService(users, roles, refreshTokens, resetTokens, encoder, jwtTokenService,
                jwtProperties, new AuthProperties(), limiter, revokedTokens, events, mapper);
        service.init();
    }

    private User activeUser(String rawPassword) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("a@example.com");
        user.setFullName("A");
        user.setPasswordHash(encoder.encode(rawPassword));
        user.setStatus(UserStatus.ACTIVE);
        return user;
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(users.existsByEmailIgnoreCase("a@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(
                new RegisterRequest("A@Example.com", "Passw0rdX", "A", null)))
                .isInstanceOf(ConflictException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void registerStoresHashedPasswordAndPublishesEvent() {
        when(users.existsByEmailIgnoreCase("a@example.com")).thenReturn(false);
        when(roles.findByName("CUSTOMER")).thenReturn(Optional.of(new Role()));

        service.register(new RegisterRequest("A@Example.com", "Passw0rdX", "A", null));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("a@example.com");
        assertThat(captor.getValue().getPasswordHash()).isNotEqualTo("Passw0rdX");
        assertThat(encoder.matches("Passw0rdX", captor.getValue().getPasswordHash())).isTrue();
        verify(events).publishRegistered(captor.getValue());
    }

    @Test
    void loginWithWrongPasswordRecordsFailureAndGivesGenericError() {
        User user = activeUser("Passw0rdX");
        when(users.findByEmailIgnoreCase("a@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.login(new LoginRequest("a@example.com", "wrong"), "1.2.3.4"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        verify(limiter).recordFailure("1.2.3.4|a@example.com");
        verify(jwtTokenService, never()).issue(any());
    }

    @Test
    void loginWithUnknownEmailLooksIdenticalToWrongPassword() {
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("nobody@example.com", "whatever1"), "1.2.3.4"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(ErrorCode.UNAUTHORIZED);
                    assertThat(e.getMessage()).isEqualTo("Invalid email or password");
                });
        verify(limiter).recordFailure("1.2.3.4|nobody@example.com");
    }

    @Test
    void loginRejectsInactiveAccountEvenWithCorrectPassword() {
        User user = activeUser("Passw0rdX");
        user.setStatus(UserStatus.LOCKED);
        when(users.findByEmailIgnoreCase("a@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.login(new LoginRequest("a@example.com", "Passw0rdX"), "1.2.3.4"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.FORBIDDEN));
    }

    @Test
    void successfulLoginIssuesTokensAndResetsLimiter() {
        User user = activeUser("Passw0rdX");
        when(users.findByEmailIgnoreCase("a@example.com")).thenReturn(Optional.of(user));
        when(jwtTokenService.issue(user)).thenReturn(new JwtTokenService.IssuedToken(
                "access", "jti-1", Instant.now().plus(Duration.ofMinutes(15))));

        TokenResponse response = service.login(new LoginRequest("a@example.com", "Passw0rdX"), "1.2.3.4");

        assertThat(response.accessToken()).isEqualTo("access");
        assertThat(response.refreshToken()).isNotBlank();
        verify(limiter).reset("1.2.3.4|a@example.com");
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokens).save(captor.capture());
        assertThat(captor.getValue().getTokenHash()).isEqualTo(TokenHasher.sha256Hex(response.refreshToken()));
    }

    @Test
    void reusingARevokedRefreshTokenRevokesEverySession() {
        UUID userId = UUID.randomUUID();
        RefreshToken stolen = new RefreshToken();
        stolen.setUserId(userId);
        stolen.setTokenHash(TokenHasher.sha256Hex("old-token"));
        stolen.setExpiresAt(Instant.now().plusSeconds(600));
        stolen.setRevokedAt(Instant.now().minusSeconds(10));
        when(refreshTokens.findByTokenHash(TokenHasher.sha256Hex("old-token"))).thenReturn(Optional.of(stolen));

        assertThatThrownBy(() -> service.refresh("old-token")).isInstanceOf(BusinessException.class);

        verify(refreshTokens).revokeAllForUser(any(UUID.class), any(Instant.class));
    }
}
