package com.tomato.live.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "tomato")
public record TomatoProperties(
        Jwt jwt,
        Cors cors,
        RateLimit rateLimit,
        Rider rider,
        Dispatch dispatch,
        Payment payment,
        Eval eval
) {
    public record Jwt(
            String secret,
            String issuer,
            long accessTokenTtlMinutes,
            long refreshTokenTtlDays
    ) {}

    public record Cors(List<String> allowedOrigins) {}

    public record RateLimit(
            boolean enabled,
            int authRequestsPerMinute,
            int defaultRequestsPerMinute,
            int locationRequestsPerMinute
    ) {}

    public record Rider(
            long staleSeconds,
            long presenceTtlSeconds,
            int defaultCapacity
    ) {}

    public record Dispatch(long offerTtlSeconds) {}

    public record Payment(
            String webhookSecret,
            long webhookToleranceSeconds
    ) {}

    public record Eval(
            boolean enabled,
            String secret,
            int maxActorsPerCall,
            double jitterMinMeters,
            double jitterMaxMeters
    ) {}
}
