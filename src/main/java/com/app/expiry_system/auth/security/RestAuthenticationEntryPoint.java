package com.app.expiry_system.auth.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Returns 401 when a protected endpoint is called without a usable access token
 * (missing, malformed, expired, or for a user that no longer exists).
 */
@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        Object reason = request.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE);
        String message = reason instanceof String text ? text : "Authentication required";
        response.setHeader("WWW-Authenticate", "Bearer");
        ApiErrorResponseWriter.write(response, HttpStatus.UNAUTHORIZED, message);
    }
}
