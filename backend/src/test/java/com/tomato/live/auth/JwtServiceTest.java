package com.tomato.live.auth;

import com.tomato.live.auth.entity.Role;
import com.tomato.live.auth.security.JwtService;
import com.tomato.live.auth.security.UserPrincipal;
import com.tomato.live.common.config.TomatoProperties;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-with-plenty-of-entropy-minimum-32-bytes!";

    private TomatoProperties props(String secret, String issuer, long accessTtlMin) {
        return new TomatoProperties(
                new TomatoProperties.Jwt(secret, issuer, accessTtlMin, 7),
                new TomatoProperties.Cors(List.of("http://localhost:5173")),
                new TomatoProperties.RateLimit(false, 60, 300, 600),
                new TomatoProperties.Rider(60, 90, 2),
                new TomatoProperties.Dispatch(30),
                new TomatoProperties.Payment("test", 300),
                new TomatoProperties.Eval(true, "", 500, 40, 1200)
        );
    }

    @Test
    void issueAndVerifyRoundTrip() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-23T06:00:00Z"), ZoneOffset.UTC);
        JwtService jwtService = new JwtService(props(SECRET, "tomato-test", 15), clock);

        String token = jwtService.issueAccessToken("u-1", "r-1", "rider@test.com", Role.RIDER);
        UserPrincipal principal = jwtService.parseAndVerify(token);

        assertThat(principal.userId()).isEqualTo("u-1");
        assertThat(principal.actorId()).isEqualTo("r-1");
        assertThat(principal.email()).isEqualTo("rider@test.com");
        assertThat(principal.role()).isEqualTo(Role.RIDER);
    }

    @Test
    void expiredTokenRejected() {
        Instant t0 = Instant.parse("2026-12-23T06:00:00Z");
        JwtService issuer = new JwtService(props(SECRET, "tomato-test", 15), Clock.fixed(t0, ZoneOffset.UTC));
        JwtService verifier = new JwtService(props(SECRET, "tomato-test", 15), Clock.fixed(t0.plusSeconds(16 * 60), ZoneOffset.UTC));

        String token = issuer.issueAccessToken("u-1", "c-1", "c@test.com", Role.CUSTOMER);
        assertThatThrownBy(() -> verifier.parseAndVerify(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void tamperedTokenRejected() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-23T06:00:00Z"), ZoneOffset.UTC);
        JwtService jwtService = new JwtService(props(SECRET, "tomato-test", 15), clock);

        String token = jwtService.issueAccessToken("u-1", "c-1", "c@test.com", Role.CUSTOMER);
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("aa") ? "bb" : "aa");

        assertThatThrownBy(() -> jwtService.parseAndVerify(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretFailsFast() {
        Clock clock = Clock.systemUTC();
        assertThatThrownBy(() -> new JwtService(props("too-short", "tomato-test", 15), clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }
}
