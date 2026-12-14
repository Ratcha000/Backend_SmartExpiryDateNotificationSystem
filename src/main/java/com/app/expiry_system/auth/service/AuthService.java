package com.app.expiry_system.auth.service;

import com.app.expiry_system.auth.dto.AuthResponse;
import com.app.expiry_system.auth.dto.LoginRequest;
import com.app.expiry_system.auth.dto.RefreshTokenRequest;
import com.app.expiry_system.auth.dto.RegisterRequest;
import com.app.expiry_system.auth.dto.UserResponse;
import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.auth.entity.RefreshToken;
import com.app.expiry_system.auth.repository.AppUserRepository;
import com.app.expiry_system.auth.repository.RefreshTokenRepository;
import com.app.expiry_system.auth.security.AppUserPrincipal;
import com.app.expiry_system.auth.security.JwtService;
import com.app.expiry_system.common.exception.InvalidTokenException;
import com.app.expiry_system.common.exception.TooManyRequestsException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final LoginAttemptService loginAttemptService;
    /** Checked against when the email does not exist, so both cases take the same (bcrypt) time. */
    private final String dummyPasswordHash;

    public AuthService(AppUserRepository appUserRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       RefreshTokenRepository refreshTokenRepository,
                       LoginAttemptService loginAttemptService) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginAttemptService = loginAttemptService;
        this.dummyPasswordHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase();

        if (appUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException("Email already exists");
        }

        AppUser user = new AppUser();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setDisplayName(request.getDisplayName().trim());
        user.setRole(request.getRole());

        if (request.getRestaurantId() != null && !request.getRestaurantId().isBlank()) {
            throw new IllegalArgumentException("Restaurant cannot be assigned during registration");
        }

        AppUser savedUser = appUserRepository.save(user);
        return buildAuthResponse(savedUser);
    }

    /**
     * Unknown email and wrong password give the same answer in the same time, so the endpoint
     * cannot be used to find out which emails have an account.
     */
    @Transactional
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase();
        if (loginAttemptService.isLocked(normalizedEmail)) {
            throw new TooManyRequestsException("Too many failed login attempts, please try again later");
        }

        AppUser user = appUserRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        String hash = user != null ? user.getPasswordHash() : dummyPasswordHash;
        boolean passwordMatches = passwordEncoder.matches(request.getPassword(), hash);

        if (user == null || !passwordMatches) {
            loginAttemptService.recordFailure(normalizedEmail);
            throw new IllegalArgumentException("Invalid credentials");
        }

        loginAttemptService.recordSuccess(normalizedEmail);
        return buildAuthResponse(user);
    }

    /**
     * Rotates the refresh token: the presented token is revoked and a new pair is issued.
     * Any failure is reported as {@link InvalidTokenException} (HTTP 401) so the client
     * knows to send the user back to the login screen.
     * Presenting a token that was already revoked is treated as token theft: every
     * refresh token of that user is revoked. The revocation must survive the 401, hence noRollbackFor.
     */
    @Transactional(noRollbackFor = InvalidTokenException.class)
    public AuthResponse refresh(RefreshTokenRequest request) {
        String refreshToken = request.getRefreshToken().trim();
        if (!jwtService.isRefreshTokenValid(refreshToken)) {
            throw new InvalidTokenException("Invalid or expired refresh token");
        }

        Instant now = Instant.now();
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash(refreshToken))
                .orElseThrow(() -> new InvalidTokenException("Invalid or expired refresh token"));

        if (stored.isRevoked()) {
            refreshTokenRepository.revokeAllActiveByUserId(stored.getUserId(), now);
            throw new InvalidTokenException("Refresh token has been revoked");
        }
        if (stored.isExpired(now)) {
            throw new InvalidTokenException("Invalid or expired refresh token");
        }

        AppUser user = appUserRepository.findById(stored.getUserId())
                .orElseThrow(() -> new InvalidTokenException("Invalid or expired refresh token"));

        stored.setRevokedAt(now);
        refreshTokenRepository.save(stored);
        return buildAuthResponse(user);
    }

    /**
     * Revokes the given refresh token. Always succeeds (idempotent), even for unknown tokens,
     * so the client can always finish logging out.
     */
    @Transactional
    public void logout(RefreshTokenRequest request) {
        refreshTokenRepository.findByTokenHash(hash(request.getRefreshToken().trim()))
                .filter(token -> !token.isRevoked())
                .ifPresent(token -> {
                    token.setRevokedAt(Instant.now());
                    refreshTokenRepository.save(token);
                });
    }

    public UserResponse getCurrentUser(AppUserPrincipal principal) {
        return toUserResponse(principal.getUser());
    }

    private AuthResponse buildAuthResponse(AppUser user) {
        String refreshToken = jwtService.generateRefreshToken(user);

        RefreshToken stored = new RefreshToken();
        stored.setUserId(user.getId());
        stored.setTokenHash(hash(refreshToken));
        stored.setExpiresAt(jwtService.extractExpiration(refreshToken));
        refreshTokenRepository.save(stored);

        return new AuthResponse(
                jwtService.generateAccessToken(user),
                refreshToken,
                toUserResponse(user));
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private UserResponse toUserResponse(AppUser user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole(), user.getRestaurantId());
    }
}
