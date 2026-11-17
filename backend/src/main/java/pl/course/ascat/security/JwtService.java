package pl.course.ascat.security;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.stereotype.Component;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import pl.course.ascat.AscatProperties;
import pl.course.ascat.web.ApiException;

/** Issues and validates HS256 JWTs carrying userId, username and role claims. */
@Component
public class JwtService {

    private static final String ISSUER = "ascat";

    private final SecretKey key;
    private final java.time.Duration ttl;

    public JwtService(AscatProperties properties, Environment environment) {
        String configuredSecret = properties.jwt() == null ? null : properties.jwt().secret();
        if (configuredSecret == null || configuredSecret.isBlank()) {
            throw new IllegalStateException("Set ASCAT_JWT_SECRET (at least 32 bytes), or enable the local dev profile");
        }
        if (!environment.acceptsProfiles(Profiles.of("dev"))
                && configuredSecret.equals("ascat-dev-jwt-secret-0123456789abcdef-0123456789abcdef")) {
            throw new IllegalStateException("The development JWT secret is forbidden outside the dev profile");
        }
        byte[] secret = configuredSecret.getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("ascat.jwt.secret must be at least 32 bytes long for HS256 signing");
        }
        this.key = Keys.hmacShaKeyFor(secret);
        this.ttl = properties.jwt().expiration();
    }

    /** Expiration instant for a token issued right now. */
    public java.time.Instant expiresAt() {
        return java.time.Instant.now().plus(ttl);
    }

    public String issue(long userId, String username, String role) {
        java.time.Instant now = java.time.Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .subject(String.valueOf(userId))
                .claim("userId", userId)
                .claim("username", username)
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    public AuthPrincipal parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(ISSUER)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            Object userIdClaim = claims.get("userId");
            if (!(userIdClaim instanceof Number userId)) {
                throw ApiException.unauthorized("Token payload does not contain a numeric userId claim");
            }
            String username = claims.get("username", String.class);
            String role = claims.get("role", String.class);
            if (username == null || username.isBlank()) {
                throw ApiException.unauthorized("Token payload does not contain a username claim");
            }
            if (!"user".equals(role) && !"admin".equals(role)) {
                throw ApiException.unauthorized("Token payload contains an unknown role");
            }
            return new AuthPrincipal(userId.longValue(), username, role);
        } catch (JwtException | IllegalArgumentException ex) {
            throw ApiException.unauthorized("Access token is invalid or expired");
        }
    }
}
