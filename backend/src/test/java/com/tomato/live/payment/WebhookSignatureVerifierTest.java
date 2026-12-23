package com.tomato.live.payment;

import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.exception.UnauthorizedException;
import com.tomato.live.payment.service.WebhookSignatureVerifier;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookSignatureVerifierTest {

    private static final String TEST_SECRET = "unit_test_webhook_secret_not_for_prod";

    private TomatoProperties props(String secret, long toleranceSeconds) {
        return new TomatoProperties(
                new TomatoProperties.Jwt("12345678901234567890123456789012", "test", 15, 7),
                new TomatoProperties.Cors(List.of("*")),
                new TomatoProperties.RateLimit(false, 60, 300, 600),
                new TomatoProperties.Rider(60, 90, 2),
                new TomatoProperties.Dispatch(30),
                new TomatoProperties.Payment(secret, toleranceSeconds),
                new TomatoProperties.Eval(true, "", 500, 40, 1200)
        );
    }

    @Test
    void validSignaturePasses() {
        Instant now = Instant.parse("2026-12-23T07:00:00Z");
        WebhookSignatureVerifier verifier = new WebhookSignatureVerifier(props(TEST_SECRET, 300), Clock.fixed(now, ZoneOffset.UTC));
        byte[] body = "{\"id\":\"pay_1\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\"o_1\",\"amount\":500}}".getBytes(StandardCharsets.UTF_8);
        String sig = verifier.computeSignatureHex(TEST_SECRET, now.getEpochSecond(), body);

        assertThatCode(() -> verifier.verifyOrThrow("t=" + now.getEpochSecond() + ",v1=" + sig, body))
                .doesNotThrowAnyException();
    }

    @Test
    void whitespaceMutationBreaksRawBodySignature() {
        Instant now = Instant.parse("2026-12-23T07:00:00Z");
        WebhookSignatureVerifier verifier = new WebhookSignatureVerifier(props(TEST_SECRET, 300), Clock.fixed(now, ZoneOffset.UTC));
        byte[] original = "{\"id\":\"pay_1\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\"o_1\",\"amount\":500}}".getBytes(StandardCharsets.UTF_8);
        byte[] mutated = "{\"id\": \"pay_1\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\"o_1\",\"amount\":500}}".getBytes(StandardCharsets.UTF_8);
        String sig = verifier.computeSignatureHex(TEST_SECRET, now.getEpochSecond(), original);

        assertThatThrownBy(() -> verifier.verifyOrThrow("t=" + now.getEpochSecond() + ",v1=" + sig, mutated))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("verification failed");
    }

    @Test
    void expiredTimestampRejectedAsReplay() {
        Instant now = Instant.parse("2026-12-23T07:00:00Z");
        long oldTs = now.minusSeconds(301).getEpochSecond();
        WebhookSignatureVerifier verifier = new WebhookSignatureVerifier(props(TEST_SECRET, 300), Clock.fixed(now, ZoneOffset.UTC));
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        String sig = verifier.computeSignatureHex(TEST_SECRET, oldTs, body);

        assertThatThrownBy(() -> verifier.verifyOrThrow("t=" + oldTs + ",v1=" + sig, body))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("tolerance");
    }

    @Test
    void missingOrMalformedHeaderRejected() {
        Instant now = Instant.parse("2026-12-23T07:00:00Z");
        WebhookSignatureVerifier verifier = new WebhookSignatureVerifier(props(TEST_SECRET, 300), Clock.fixed(now, ZoneOffset.UTC));
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> verifier.verifyOrThrow(null, body)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> verifier.verifyOrThrow("v1=abc", body)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> verifier.verifyOrThrow("t=notanumber,v1=abc", body)).isInstanceOf(UnauthorizedException.class);
    }
}
