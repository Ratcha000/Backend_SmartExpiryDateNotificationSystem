package com.app.expiry_system.common.exception;

/**
 * Authenticated user lacks permission for the requested action. Mapped to HTTP 403.
 */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
