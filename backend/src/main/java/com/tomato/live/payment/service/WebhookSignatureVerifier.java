package com.tomato.live.payment.service;

import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.exception.UnauthorizedException;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;

/**
 * Verifies X-Signature: t=<unix_seconds>,v1=<hex_signature>
 * using HMAC-SHA256 over "<timestamp>.<rawBodyBytes>" with constant-time comparison
 * and replay-window tolerance.
 */
@Component
public class WebhookSignatureVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final HexFormat HEX = HexFormat.of();

    private final TomatoProperties properties;
    private final Clock clock;

    public WebhookSignatureVerifier(TomatoProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public void verifyOrThrow(String signatureHeader, byte[] rawBody) {
        String secret = properties.payment().webhookSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("PAYMENT_WEBHOOK_SECRET is not configured");
        }
        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new UnauthorizedException("MISSING_WEBHOOK_SIGNATURE", "Missing X-Signature header");
        }

        ParsedSignature parsed = parseHeader(signatureHeader);
        long nowSeconds = clock.instant().getEpochSecond();
        long toleranceSeconds = properties.payment().webhookToleranceSeconds();
        if (Math.abs(nowSeconds - parsed.timestampSeconds()) > toleranceSeconds) {
            throw new UnauthorizedException("WEBHOOK_TIMESTAMP_EXPIRED",
                    "Webhook signature timestamp is outside allowed tolerance");
        }

        String expectedHex = computeSignatureHex(secret, parsed.timestampSeconds(), rawBody);
        byte[] expectedBytes = expectedHex.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = parsed.v1Hex().toLowerCase().getBytes(StandardCharsets.UTF_8);

        if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
            throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Webhook signature verification failed");
        }
    }

    public String computeSignatureHex(String secret, long timestampSeconds, byte[] rawBody) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
            mac.update(Long.toString(timestampSeconds).getBytes(StandardCharsets.UTF_8));
            mac.update((byte) '.');
            mac.update(rawBody);
            return HEX.formatHex(mac.doFinal());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Unable to compute HMAC-SHA256 signature", ex);
        }
    }

    private ParsedSignature parseHeader(String header) {
        Long timestamp = null;
        String v1 = null;

        for (String part : header.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) {
                continue;
            }
            String key = kv[0].trim();
            String val = kv[1].trim();
            if ("t".equals(key)) {
                try {
                    timestamp = Long.parseLong(val);
                } catch (NumberFormatException ex) {
                    throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE", "Invalid timestamp in X-Signature");
                }
            } else if ("v1".equals(key)) {
                v1 = val;
            }
        }

        if (timestamp == null || v1 == null || v1.isBlank()) {
            throw new UnauthorizedException("INVALID_WEBHOOK_SIGNATURE",
                    "X-Signature must contain t=<unix_seconds>,v1=<hex_signature>");
        }
        return new ParsedSignature(timestamp, v1);
    }

    private record ParsedSignature(long timestampSeconds, String v1Hex) {}
}
