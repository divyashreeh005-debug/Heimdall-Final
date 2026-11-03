package com.heimdall.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Small in-memory brute-force guard for sign-in. Keyed by client address plus e-mail so one
 * attacker cannot lock out a victim from every location. State is per instance; run a shared
 * limiter (gateway or Redis) if the backend is ever scaled horizontally.
 */
@Service
public class LoginAttemptService {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);
    private static final int CLEANUP_THRESHOLD = 10_000;

    private record Entry(int failures, Instant windowStart) {}

    private final ConcurrentHashMap<String, Entry> attempts = new ConcurrentHashMap<>();

    public static String key(String clientAddress, String email) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        return (clientAddress == null ? "unknown" : clientAddress) + "|" + normalizedEmail;
    }

    public void checkAllowed(String key) {
        Entry entry = attempts.get(key);
        if (entry == null) return;
        if (expired(entry)) {
            attempts.remove(key, entry);
            return;
        }
        if (entry.failures() >= MAX_FAILURES) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed sign-in attempts. Please wait 15 minutes and try again.");
        }
    }

    public void recordFailure(String key) {
        if (attempts.size() > CLEANUP_THRESHOLD) {
            attempts.entrySet().removeIf(e -> expired(e.getValue()));
        }
        Instant now = Instant.now();
        attempts.merge(key, new Entry(1, now), (current, ignored) ->
                expired(current) ? new Entry(1, now) : new Entry(current.failures() + 1, current.windowStart()));
    }

    public void recordSuccess(String key) {
        attempts.remove(key);
    }

    private boolean expired(Entry entry) {
        return entry.windowStart().plus(WINDOW).isBefore(Instant.now());
    }
}
