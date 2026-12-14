package com.app.expiry_system.auth.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Per-IP request limits on the endpoints worth guessing against (login, register, refresh, invite codes).
 * Limits are generous on purpose: a whole class on campus Wi-Fi shares one public IP.
 * The client IP comes from {@code request.getRemoteAddr()}; behind a reverse proxy set
 * {@code server.forward-headers-strategy=native} so it is the real client, not the proxy.
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

    static final String MESSAGE = "Too many requests, please try again later";
    private static final int MAX_TRACKED_KEYS = 50_000;

    private record Rule(String name, String method, String pathPrefix, int limit, Duration window) {
        boolean matches(HttpServletRequest request) {
            return method.equalsIgnoreCase(request.getMethod()) && request.getRequestURI().startsWith(pathPrefix);
        }
    }

    private record Window(long startMillis, int count) {
    }

    private final boolean enabled;
    private final List<Rule> rules;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public AuthRateLimitFilter(@Value("${app.security.rate-limit.enabled:true}") boolean enabled,
                               @Value("${app.security.rate-limit.login-per-minute:30}") int loginPerMinute,
                               @Value("${app.security.rate-limit.register-per-hour:30}") int registerPerHour) {
        this.enabled = enabled;
        this.rules = List.of(
                new Rule("login", "POST", "/api/auth/login", loginPerMinute, Duration.ofMinutes(1)),
                new Rule("register", "POST", "/api/auth/register", registerPerHour, Duration.ofHours(1)),
                new Rule("refresh", "POST", "/api/auth/refresh", 60, Duration.ofMinutes(1)),
                new Rule("join", "POST", "/api/restaurants/join", 20, Duration.ofMinutes(1)),
                new Rule("invite", "GET", "/api/restaurants/invite/", 20, Duration.ofMinutes(1))
        );
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled || rules.stream().noneMatch(rule -> rule.matches(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        for (Rule rule : rules) {
            if (rule.matches(request) && !tryAcquire(rule, request.getRemoteAddr())) {
                response.setHeader("Retry-After", String.valueOf(rule.window().toSeconds()));
                ApiErrorResponseWriter.write(response, HttpStatus.TOO_MANY_REQUESTS, MESSAGE);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private boolean tryAcquire(Rule rule, String clientIp) {
        long now = System.currentTimeMillis();
        long windowMillis = rule.window().toMillis();
        if (windows.size() > MAX_TRACKED_KEYS) {
            windows.values().removeIf(window -> now - window.startMillis() >= Duration.ofHours(1).toMillis());
        }
        Window updated = windows.compute(rule.name() + "|" + clientIp, (key, current) ->
                current == null || now - current.startMillis() >= windowMillis
                        ? new Window(now, 1)
                        : new Window(current.startMillis(), current.count() + 1));
        return updated.count() <= rule.limit();
    }
}
