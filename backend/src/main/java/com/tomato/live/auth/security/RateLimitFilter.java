package com.tomato.live.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.common.api.ApiErrorResponse;
import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.filter.CorrelationIdFilter;
import com.tomato.live.config.redis.RedisKeys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * Distributed fixed-window rate limiter backed by atomic Redis Lua script.
 * Fails open with a warning if Redis is momentarily unavailable so core APIs stay reachable.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>(
            "local current = redis.call('INCR', KEYS[1]); " +
            "if current == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]); end; " +
            "return current;",
            Long.class
    );

    private final StringRedisTemplate redis;
    private final TomatoProperties properties;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(StringRedisTemplate redis, TomatoProperties properties, ObjectMapper objectMapper) {
        this.redis = redis;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!properties.rateLimit().enabled()) {
            return true;
        }
        String path = request.getRequestURI();
        return path.startsWith("/actuator/")
                || path.startsWith("/docs")
                || path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs")
                || path.equals("/api/payments/webhook");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        String scope;
        int limitPerMinute;

        if (path.startsWith("/api/auth/")) {
            scope = "auth";
            limitPerMinute = properties.rateLimit().authRequestsPerMinute();
        } else if (path.matches("^/api/riders/[^/]+/location$")) {
            scope = "location";
            limitPerMinute = properties.rateLimit().locationRequestsPerMinute();
        } else {
            scope = "api";
            limitPerMinute = properties.rateLimit().defaultRequestsPerMinute();
        }

        String subject = resolveSubject(request);
        String key = RedisKeys.rateLimit(scope, subject);

        try {
            Long count = redis.execute(INCREMENT_SCRIPT, List.of(key), "60");
            if (count != null && count > limitPerMinute) {
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setHeader("Retry-After", "60");
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                ApiErrorResponse error = new ApiErrorResponse(
                        Instant.now(),
                        HttpStatus.TOO_MANY_REQUESTS.value(),
                        HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(),
                        "RATE_LIMITED",
                        "Too many requests. Please retry shortly.",
                        path,
                        MDC.get(CorrelationIdFilter.MDC_TRACE_ID),
                        null
                );
                objectMapper.writeValue(response.getOutputStream(), error);
                return;
            }
        } catch (RuntimeException ex) {
            log.warn("Rate limiter bypassed due to Redis error on {}: {}", path, ex.getMessage());
        }

        filterChain.doFilter(request, response);
    }

    private String resolveSubject(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal) {
            return principal.userId();
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
