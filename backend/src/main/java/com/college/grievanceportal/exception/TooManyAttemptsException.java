package com.college.grievanceportal.exception;

import java.time.Duration;

/**
 * Thrown when someone has entered too many wrong passwords and has to wait.
 */
public class TooManyAttemptsException extends RuntimeException {

    private final Duration retryAfter;

    public TooManyAttemptsException(Duration retryAfter) {
        super("Too many wrong passwords. Try again in " + minutes(retryAfter));
        this.retryAfter = retryAfter;
    }

    public Duration getRetryAfter() {
        return retryAfter;
    }

    private static String minutes(Duration duration) {
        long minutes = duration.plusSeconds(59).toMinutes();
        return minutes <= 1 ? "1 minute" : minutes + " minutes";
    }
}
