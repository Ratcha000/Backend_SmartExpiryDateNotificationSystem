package com.app.expiry_system.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.app.expiry_system.auth.security.JwtService;
import org.junit.jupiter.api.Test;

/**
 * The app must refuse to start without a strong JWT secret (no hard-coded fallback outside the dev profile).
 */
class JwtServiceSecretTest {

    @Test
    void missingSecret_failsFast() {
        assertThrows(IllegalStateException.class, () -> new JwtService("", 15, 7));
        assertThrows(IllegalStateException.class, () -> new JwtService(null, 15, 7));
    }

    @Test
    void shortSecret_failsFast() {
        assertThrows(IllegalStateException.class, () -> new JwtService("too-short-secret", 15, 7));
    }

    @Test
    void strongSecret_isAccepted() {
        assertDoesNotThrow(() -> new JwtService("0123456789abcdef0123456789abcdef", 15, 7));
    }
}
