package com.app.expiry_system.common.exception;

/**
 * Token is missing, malformed, expired or revoked. Mapped to HTTP 401.
 */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String message) {
        super(message);
    }
}
