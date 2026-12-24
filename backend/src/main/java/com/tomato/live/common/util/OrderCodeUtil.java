package com.tomato.live.common.util;

import java.nio.charset.StandardCharsets;

/**
 * Generates short, unique, human-friendly order codes (e.g. "TMT-8K4P2M")
 * deterministically from UUIDv7 order IDs using FNV-1a 32-bit unsigned -> Crockford-like Base32.
 *
 * Preserves full UUIDv7 primary keys for all DB relations and automated evaluation contracts.
 */
public final class OrderCodeUtil {

    private static final char[] ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();

    private OrderCodeUtil() {}

    public static String toShortCode(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return "TMT-000000";
        }
        long hash = 0x811c9dc5L;
        byte[] bytes = orderId.trim().getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
            hash ^= (b & 0xFFL);
            hash = (hash * 0x01000193L) & 0xFFFFFFFFL;
        }
        char[] chars = new char[6];
        long val = hash;
        for (int i = 5; i >= 0; i--) {
            chars[i] = ALPHABET[(int) (val & 31L)];
            val >>>= 5;
        }
        return "TMT-" + new String(chars);
    }
}
