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

    public AuthService(AppUserRepository appUserRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       RefreshTokenRepository refreshTokenRepository) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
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

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase();
        AppUser user = appUserRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Invalid credentials");
        }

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
