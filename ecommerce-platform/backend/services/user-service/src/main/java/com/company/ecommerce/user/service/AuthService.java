package com.company.ecommerce.user.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ConflictException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.user.config.AuthProperties;
import com.company.ecommerce.user.config.JwtProperties;
import com.company.ecommerce.user.dto.request.LoginRequest;
import com.company.ecommerce.user.dto.request.RegisterRequest;
import com.company.ecommerce.user.dto.request.ResetPasswordRequest;
import com.company.ecommerce.user.dto.response.TokenResponse;
import com.company.ecommerce.user.dto.response.UserResponse;
import com.company.ecommerce.user.entity.PasswordResetToken;
import com.company.ecommerce.user.entity.RefreshToken;
import com.company.ecommerce.user.entity.Role;
import com.company.ecommerce.user.entity.User;
import com.company.ecommerce.user.mapper.UserMapper;
import com.company.ecommerce.user.repository.PasswordResetTokenRepository;
import com.company.ecommerce.user.repository.RefreshTokenRepository;
import com.company.ecommerce.user.repository.RoleRepository;
import com.company.ecommerce.user.repository.UserRepository;
import com.company.ecommerce.user.security.JwtTokenService;
import com.company.ecommerce.user.security.LoginAttemptLimiter;
import com.company.ecommerce.user.security.RevokedTokenStore;
import com.company.ecommerce.user.security.TokenHasher;
import jakarta.annotation.PostConstruct;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {

    public static final String DEFAULT_ROLE = "CUSTOMER";

    private final UserRepository users;
    private final RoleRepository roles;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordResetTokenRepository resetTokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final JwtProperties jwtProperties;
    private final AuthProperties authProperties;
    private final LoginAttemptLimiter limiter;
    private final RevokedTokenStore revokedTokens;
    private final UserEventPublisher events;
    private final UserMapper mapper;

    /** Verified against when the e-mail is unknown, so response time does not reveal which e-mails exist. */
    private String dummyHash;

    public AuthService(UserRepository users,
                       RoleRepository roles,
                       RefreshTokenRepository refreshTokens,
                       PasswordResetTokenRepository resetTokens,
                       PasswordEncoder passwordEncoder,
                       JwtTokenService jwtTokenService,
                       JwtProperties jwtProperties,
                       AuthProperties authProperties,
                       LoginAttemptLimiter limiter,
                       RevokedTokenStore revokedTokens,
                       UserEventPublisher events,
                       UserMapper mapper) {
        this.users = users;
        this.roles = roles;
        this.refreshTokens = refreshTokens;
        this.resetTokens = resetTokens;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.jwtProperties = jwtProperties;
        this.authProperties = authProperties;
        this.limiter = limiter;
        this.revokedTokens = revokedTokens;
        this.events = events;
        this.mapper = mapper;
    }

    @PostConstruct
    void init() {
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = normalize(request.email());
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Email is already registered");
        }
        Role customer = roles.findByName(DEFAULT_ROLE)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_ERROR, "Default role is missing"));

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setPhone(request.phone());
        user.getRoles().add(customer);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("Email is already registered");
        }
        events.publishRegistered(user);
        return mapper.toResponse(user);
    }

    @Transactional
    public TokenResponse login(LoginRequest request, String clientIp) {
        String email = normalize(request.email());
        String subject = clientIp + "|" + email;
        limiter.assertAllowed(subject);

        Optional<User> found = users.findByEmailIgnoreCase(email);
        String hash = found.map(User::getPasswordHash).orElse(dummyHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if (found.isEmpty() || !passwordMatches) {
            limiter.recordFailure(subject);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Invalid email or password");
        }

        User user = found.get();
        if (!user.isActive()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Account is not active");
        }
        limiter.reset(subject);
        return issueTokens(user);
    }

    /**
     * Rotates the refresh token. Presenting an already-revoked token means it was stolen or replayed, so every
     * session of that user is revoked; the revocation must commit even though we then answer 401.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenResponse refresh(String refreshToken) {
        Instant now = Instant.now();
        RefreshToken stored = refreshTokens.findByTokenHash(TokenHasher.sha256Hex(refreshToken))
                .orElseThrow(AuthService::invalidRefreshToken);

        if (stored.isRevoked()) {
            refreshTokens.revokeAllForUser(stored.getUserId(), now);
            throw invalidRefreshToken();
        }
        if (stored.isExpired(now)) {
            throw invalidRefreshToken();
        }
        User user = users.findById(stored.getUserId()).orElseThrow(AuthService::invalidRefreshToken);
        if (!user.isActive()) {
            throw invalidRefreshToken();
        }

        stored.setRevokedAt(now);
        return issueTokens(user);
    }

    @Transactional
    public void logout(Jwt accessToken, String refreshToken) {
        UUID userId = UUID.fromString(accessToken.getSubject());
        refreshTokens.findByTokenHash(TokenHasher.sha256Hex(refreshToken))
                .filter(token -> token.getUserId().equals(userId) && !token.isRevoked())
                .ifPresent(token -> token.setRevokedAt(Instant.now()));

        Instant expiresAt = accessToken.getExpiresAt();
        if (accessToken.getId() != null && expiresAt != null) {
            revokedTokens.revoke(accessToken.getId(), Duration.between(Instant.now(), expiresAt));
        }
    }

    /** Always succeeds from the caller's point of view, so it cannot be used to discover registered e-mails. */
    @Transactional
    public void forgotPassword(String emailRaw) {
        users.findByEmailIgnoreCase(normalize(emailRaw)).filter(User::isActive).ifPresent(user -> {
            String token = TokenHasher.randomToken();
            PasswordResetToken entity = new PasswordResetToken();
            entity.setUserId(user.getId());
            entity.setTokenHash(TokenHasher.sha256Hex(token));
            entity.setExpiresAt(Instant.now().plus(authProperties.getPasswordResetTtl()));
            resetTokens.save(entity);
            events.publishPasswordResetRequested(user, token);
        });
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        Instant now = Instant.now();
        PasswordResetToken token = resetTokens.findByTokenHash(TokenHasher.sha256Hex(request.token()))
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_ERROR, "Invalid or expired token"));
        User user = users.findById(token.getUserId())
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_ERROR, "Invalid or expired token"));

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        token.setUsedAt(now);
        refreshTokens.revokeAllForUser(user.getId(), now);
    }

    private TokenResponse issueTokens(User user) {
        JwtTokenService.IssuedToken access = jwtTokenService.issue(user);

        String refreshValue = TokenHasher.randomToken();
        RefreshToken refresh = new RefreshToken();
        refresh.setUserId(user.getId());
        refresh.setTokenHash(TokenHasher.sha256Hex(refreshValue));
        refresh.setExpiresAt(Instant.now().plus(jwtProperties.getRefreshTokenTtl()));
        refreshTokens.save(refresh);

        long expiresIn = Duration.between(Instant.now(), access.expiresAt()).toSeconds();
        return TokenResponse.bearer(access.value(), refreshValue, expiresIn);
    }

    private static BusinessException invalidRefreshToken() {
        return new BusinessException(ErrorCode.UNAUTHORIZED, "Invalid refresh token");
    }

    static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
