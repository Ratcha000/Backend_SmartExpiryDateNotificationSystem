package com.app.expiry_system.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Locks an email for a while after too many wrong passwords, so one account cannot be brute-forced
 * even from many IP addresses. Kept in memory: a restart clears it, which is acceptable for one instance.
 */
@Service
public class LoginAttemptService {

    private static final int MAX_TRACKED_EMAILS = 10_000;

    private final int maxFailures;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();

    @Autowired
    public LoginAttemptService(@Value("${app.security.login.max-failures:5}") int maxFailures,
                               @Value("${app.security.login.lock-minutes:15}") long lockMinutes) {
        this(maxFailures, Duration.ofMinutes(lockMinutes), Clock.systemUTC());
    }

    LoginAttemptService(int maxFailures, Duration window, Clock clock) {
        this.maxFailures = maxFailures;
        this.window = window;
        this.clock = clock;
    }

    public boolean isLocked(String email) {
        Attempts current = attempts.get(email);
        return current != null && !current.isExpired(clock.instant(), window) && current.failures >= maxFailures;
    }

    public void recordFailure(String email) {
        Instant now = clock.instant();
        if (attempts.size() > MAX_TRACKED_EMAILS) {
            attempts.values().removeIf(entry -> entry.isExpired(now, window));
        }
        attempts.compute(email, (key, current) -> current == null || current.isExpired(now, window)
                ? new Attempts(1, now)
                : new Attempts(current.failures + 1, now));
    }

    public void recordSuccess(String email) {
        attempts.remove(email);
    }

    /** The lock lasts {@code window} after the most recent failure. */
    private record Attempts(int failures, Instant lastFailureAt) {
        boolean isExpired(Instant now, Duration window) {
            return lastFailureAt.plus(window).isBefore(now);
        }
    }
}
