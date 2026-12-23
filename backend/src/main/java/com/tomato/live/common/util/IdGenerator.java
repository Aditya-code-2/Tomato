package com.tomato.live.common.util;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

/**
 * Generates RFC 9562 time-ordered UUIDv7 strings.
 * Preserves InnoDB clustered-index append locality while keeping API string IDs.
 */
public final class IdGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();

    private IdGenerator() {}

    public static String nextId() {
        return nextUuidV7().toString();
    }

    public static UUID nextUuidV7() {
        long timestampMs = Instant.now().toEpochMilli();
        long randA = RANDOM.nextInt(1 << 12);
        long randB = RANDOM.nextLong() & 0x3FFF_FFFF_FFFF_FFFFL;

        long msb = (timestampMs << 16) | 0x7000L | randA;
        long lsb = 0x8000_0000_0000_0000L | randB;
        return new UUID(msb, lsb);
    }
}
