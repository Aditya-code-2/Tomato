package com.tomato.live.auth.security;

import com.tomato.live.auth.entity.Role;
import com.tomato.live.common.config.TomatoProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
public class JwtService {

    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_ACTOR_ID = "actor_id";
    public static final String CLAIM_EMAIL = "email";

    private final SecretKey signingKey;
    private final String issuer;
    private final long accessTokenTtlMinutes;
    private final Clock clock;

    public JwtService(TomatoProperties properties, Clock clock) {
        String secret = properties.jwt().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes long");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.issuer = properties.jwt().issuer();
        this.accessTokenTtlMinutes = properties.jwt().accessTokenTtlMinutes();
        this.clock = clock;
    }

    public String issueAccessToken(String userId, String actorId, String email, Role role) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(accessTokenTtlMinutes, ChronoUnit.MINUTES);
        return Jwts.builder()
                .issuer(issuer)
                .subject(userId)
                .claim(CLAIM_ACTOR_ID, actorId)
                .claim(CLAIM_EMAIL, email)
                .claim(CLAIM_ROLE, role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public UserPrincipal parseAndVerify(String token) throws JwtException {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String userId = claims.getSubject();
        String actorId = claims.get(CLAIM_ACTOR_ID, String.class);
        String email = claims.get(CLAIM_EMAIL, String.class);
        String roleStr = claims.get(CLAIM_ROLE, String.class);
        if (userId == null || actorId == null || roleStr == null) {
            throw new JwtException("Missing required JWT claims");
        }
        return new UserPrincipal(userId, actorId, email, Role.valueOf(roleStr));
    }

    public long getAccessTokenTtlSeconds() {
        return accessTokenTtlMinutes * 60L;
    }
}
