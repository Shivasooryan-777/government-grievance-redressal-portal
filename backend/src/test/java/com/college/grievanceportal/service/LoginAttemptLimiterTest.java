package com.college.grievanceportal.service;

import com.college.grievanceportal.exception.TooManyAttemptsException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoginAttemptLimiterTest {

    private static final String EMAIL = "asha@example.com";
    private static final String HOME = "203.0.113.5";

    private Instant now = Instant.parse("2027-01-02T10:00:00Z");
    private final LoginAttemptLimiter limiter = new LoginAttemptLimiter(new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    });

    @Test
    @DisplayName("After 5 wrong passwords even the right one is refused, until 15 minutes have passed")
    void wrongPasswords_areLimited() {
        wrongPasswords(5, EMAIL, HOME);

        now = now.plus(Duration.ofMinutes(4));
        TooManyAttemptsException refused =
                assertThrows(TooManyAttemptsException.class, () -> signIn(EMAIL, HOME));
        assertEquals("Too many wrong passwords. Try again in 11 minutes", refused.getMessage());

        now = now.plus(Duration.ofMinutes(11));
        signIn(EMAIL, HOME);
    }

    @Test
    @DisplayName("Someone else's wrong passwords do not lock the real owner out")
    void otherAddressesAndAccounts_areNotAffected() {
        wrongPasswords(5, EMAIL, "198.51.100.9");

        signIn(EMAIL, HOME);
        signIn("other@example.com", "198.51.100.9");
    }

    @Test
    @DisplayName("Signing in successfully clears earlier mistakes")
    void success_startsAfresh() {
        wrongPasswords(4, EMAIL, HOME);
        signIn(EMAIL, HOME);
        wrongPasswords(4, EMAIL, HOME);
        signIn(EMAIL, HOME);
    }

    @Test
    @DisplayName("One address cannot try many accounts, but successful sign-ins never use up its limit")
    void oneAddress_cannotTryManyAccounts() {
        for (int i = 0; i < 200; i++) {
            signIn("colleague" + i + "@example.com", HOME);
        }
        for (int i = 0; i < 50; i++) {
            wrongPasswords(1, "victim" + i + "@example.com", HOME);
        }
        assertThrows(TooManyAttemptsException.class, () -> signIn("new@example.com", HOME));
        signIn("new@example.com", "198.51.100.9");
    }

    @Test
    @DisplayName("Problems on our side do not count as wrong passwords")
    void otherErrors_doNotCount() {
        for (int i = 0; i < 60; i++) {
            assertThrows(IllegalStateException.class, () -> limiter.attempt(EMAIL, HOME, () -> {
                throw new IllegalStateException("database unreachable");
            }));
        }
        signIn(EMAIL, HOME);
    }

    private void signIn(String email, String address) {
        assertEquals("welcome", limiter.attempt(email, address, () -> "welcome"));
    }

    private void wrongPasswords(int times, String email, String address) {
        for (int i = 0; i < times; i++) {
            assertThrows(BadCredentialsException.class, () -> limiter.attempt(email, address, () -> {
                throw new BadCredentialsException("wrong");
            }));
        }
    }
}
