package com.college.grievanceportal.config;

import com.college.grievanceportal.model.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Component
public class JwtProvider {

    /** Start of the example key that was once published in this repository. Anyone could sign tokens with it. */
    private static final String PUBLISHED_KEY_START = "ThisIsAVeryLongSecretKey";

    private final SecretKey signInKey;
    private final long expiration;

    /** Checks the secret straight away, so a badly configured app never starts. */
    public JwtProvider(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms}") long expiration) {
        this.signInKey = readKey(secret);
        this.expiration = expiration;
    }

    public String generateToken(User user) {
        if (user == null || user.getId() == null || user.getEmail() == null || user.getRole() == null) {
            throw new IllegalArgumentException("Cannot generate a token for an incomplete user");
        }
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", user.getRole().name());
        claims.put("userId", user.getId());

        return Jwts.builder()
                .claims(claims)
                .subject(user.getEmail())
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(signInKey, Jwts.SIG.HS256)
                .compact();
    }

    public String extractEmail(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    private boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    public boolean validateToken(String token, User user) {
        if (token == null || user == null || user.getEmail() == null) {
            return false;
        }
        try {
            final String email = extractEmail(token);
            return user.getEmail().equals(email) && !isTokenExpired(token);
        } catch (RuntimeException ex) {
            return false;
        }
    }
    
    public boolean validateToken(String token) {
        try {
            extractAllClaims(token);
            return !isTokenExpired(token);
        } catch (Exception e) {
            return false;
        }
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(signInKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private static SecretKey readKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET is not set. Create one with: openssl rand -base64 48");
        }
        byte[] keyBytes;
        SecretKey key;
        try {
            keyBytes = Decoders.BASE64.decode(secret.trim());
            key = Keys.hmacShaKeyFor(keyBytes);
        } catch (RuntimeException ex) {
            // The cause is left out because its message can contain part of the secret
            throw new IllegalStateException(
                    "JWT_SECRET must be valid Base64 and at least 256 bits. Create one with: openssl rand -base64 48");
        }
        if (new String(keyBytes, StandardCharsets.UTF_8).startsWith(PUBLISHED_KEY_START)) {
            throw new IllegalStateException(
                    "JWT_SECRET is the public example from GitHub. Create your own with: openssl rand -base64 48");
        }
        return key;
    }
}