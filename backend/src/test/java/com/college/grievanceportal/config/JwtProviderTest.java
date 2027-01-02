package com.college.grievanceportal.config;

import com.college.grievanceportal.model.entity.User;
import com.college.grievanceportal.model.enums.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtProviderTest {

    private static final long ONE_HOUR = 3_600_000;

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "c2hvcnQ=", "your-super-secret-key-for-jwt-must-be-at-least-256-bits-long"})
    @DisplayName("The app refuses to start with a missing, short or malformed secret, without printing it")
    void unusableSecret_isRefused(String secret) {
        IllegalStateException refused =
                assertThrows(IllegalStateException.class, () -> new JwtProvider(secret, ONE_HOUR));

        assertTrue(refused.getMessage().startsWith("JWT_SECRET"));
        assertNull(refused.getCause());
    }

    @Test
    @DisplayName("The app refuses to start with the example secret that was published on GitHub")
    void publishedSecret_isRefused() {
        String published = encode("ThisIsAVeryLongSecretKeyForJWTSigningPurposes1234567890");

        assertThrows(IllegalStateException.class, () -> new JwtProvider(published, ONE_HOUR));
    }

    @Test
    @DisplayName("A token is accepted only by an app with the same secret")
    void tokens_belongToOneSecret() {
        JwtProvider ours = new JwtProvider(encode("a-private-secret-used-only-by-this-test-1"), ONE_HOUR);
        JwtProvider theirs = new JwtProvider(encode("a-private-secret-used-only-by-this-test-2"), ONE_HOUR);
        User citizen = User.builder().id(1L).email("asha@example.com").role(Role.CITIZEN).build();

        String token = ours.generateToken(citizen);

        assertTrue(ours.validateToken(token, citizen));
        assertEquals("asha@example.com", ours.extractEmail(token));
        assertFalse(theirs.validateToken(token));
    }

    private String encode(String secret) {
        return Base64.getEncoder().encodeToString(secret.getBytes(StandardCharsets.UTF_8));
    }
}
