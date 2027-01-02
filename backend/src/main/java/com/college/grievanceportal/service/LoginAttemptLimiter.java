package com.college.grievanceportal.service;

import com.college.grievanceportal.exception.TooManyAttemptsException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Stops password guessing by limiting wrong passwords.
 *
 * <p>The limit for one account applies per internet address, not to the account as a whole.
 * Otherwise anyone who knows an officer's email could keep that officer locked out.
 *
 * <p>Counts are kept in memory: they cost no database queries and start afresh after a restart.
 * Running several copies of the backend would need a shared store.
 */
@Component
@Slf4j
public class LoginAttemptLimiter {

    static final int MAX_PER_ACCOUNT = 5;

    /** Much higher, because a whole office or mobile network can share one address. */
    static final int MAX_PER_ADDRESS = 50;

    static final Duration WINDOW = Duration.ofMinutes(15);

    private static final int CLEAN_UP_ABOVE = 10_000;

    private record Window(int attempts, Instant endsAt) {
    }

    private final Map<String, Window> windows = new HashMap<>();
    private final Clock clock;

    public LoginAttemptLimiter() {
        this(Clock.systemUTC());
    }

    LoginAttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    /**
     * Runs the sign-in unless this address has used up its attempts.
     * Attempts are counted before the password is checked, so sending many at once does not get around the limit.
     */
    public <T> T attempt(String email, String address, Supplier<T> signIn) {
        String accountKey = address + " " + email;
        count(accountKey, MAX_PER_ACCOUNT);
        try {
            count(address, MAX_PER_ADDRESS);
        } catch (TooManyAttemptsException e) {
            uncount(accountKey);
            throw e;
        }

        try {
            T result = signIn.get();
            forget(accountKey);
            uncount(address);
            return result;
        } catch (BadCredentialsException e) {
            throw e;
        } catch (RuntimeException e) {
            // Not a wrong password (for example, the database was unreachable), so it does not count
            uncount(accountKey);
            uncount(address);
            throw e;
        }
    }

    private synchronized void count(String key, int max) {
        Instant now = clock.instant();
        if (windows.size() > CLEAN_UP_ABOVE) {
            windows.values().removeIf(window -> !now.isBefore(window.endsAt()));
        }
        Window window = windows.get(key);
        if (window == null || !now.isBefore(window.endsAt())) {
            window = new Window(0, now.plus(WINDOW));
        }
        if (window.attempts() >= max) {
            log.warn("Sign-in refused: {} wrong passwords within {} minutes", max, WINDOW.toMinutes());
            throw new TooManyAttemptsException(Duration.between(now, window.endsAt()));
        }
        windows.put(key, new Window(window.attempts() + 1, window.endsAt()));
    }

    private synchronized void uncount(String key) {
        windows.computeIfPresent(key, (k, window) ->
                window.attempts() <= 1 ? null : new Window(window.attempts() - 1, window.endsAt()));
    }

    private synchronized void forget(String key) {
        windows.remove(key);
    }
}
