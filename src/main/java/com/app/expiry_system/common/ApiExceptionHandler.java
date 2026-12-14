package com.app.expiry_system.common;

import com.app.expiry_system.common.exception.ForbiddenException;
import com.app.expiry_system.common.exception.InvalidTokenException;
import com.app.expiry_system.common.exception.TooManyRequestsException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns exceptions into the standard error JSON. Messages written by our own code are passed through
 * (the app translates them); anything unexpected is logged and answered with a generic message,
 * so internal details (SQL, stack traces, responses of external APIs) never reach the client.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Messages of these prefixes carry the external API's response after the ':'; only the prefix is public. */
    private static final List<String> UPSTREAM_PREFIXES = List.of(
            "KKU AI", "Market price", "Cannot read market product catalog");

    @ExceptionHandler({IllegalArgumentException.class, BadCredentialsException.class})
    public ResponseEntity<Map<String, Object>> handleBadRequest(RuntimeException exception) {
        return build(HttpStatus.BAD_REQUEST, publicMessage(exception.getMessage()));
    }

    @ExceptionHandler(InvalidTokenException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidToken(InvalidTokenException exception) {
        return build(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    @ExceptionHandler({ForbiddenException.class, AccessDeniedException.class})
    public ResponseEntity<Map<String, Object>> handleForbidden(RuntimeException exception) {
        return build(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<Map<String, Object>> handleTooManyRequests(TooManyRequestsException exception) {
        return build(HttpStatus.TOO_MANY_REQUESTS, exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage())
                .orElse("Validation failed");
        return build(HttpStatus.BAD_REQUEST, message);
    }

    /** Broken JSON or wrong value types: the parser's message names internal classes, so it is not returned. */
    @ExceptionHandler({HttpMessageNotReadableException.class, TypeMismatchException.class})
    public ResponseEntity<Map<String, Object>> handleUnreadable(Exception exception) {
        return build(HttpStatus.BAD_REQUEST, "Malformed request");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception exception) {
        // Spring MVC errors (404 no route, 405 wrong method, missing parameter, ...) know their own status
        if (exception instanceof ErrorResponse errorResponse) {
            HttpStatusCode status = errorResponse.getStatusCode();
            HttpStatus resolved = HttpStatus.resolve(status.value());
            return build(resolved != null ? resolved : HttpStatus.BAD_REQUEST,
                    resolved != null ? resolved.getReasonPhrase() : "Request failed");
        }
        log.error("Unhandled exception", exception);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error");
    }

    private String publicMessage(String message) {
        if (message == null) {
            return null;
        }
        for (String prefix : UPSTREAM_PREFIXES) {
            if (message.startsWith(prefix)) {
                log.warn("External service error: {}", message);
                int colon = message.indexOf(':');
                return colon > 0 ? message.substring(0, colon) : prefix;
            }
        }
        return message;
    }

    private ResponseEntity<Map<String, Object>> build(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(ApiErrorBody.of(status, message));
    }
}
