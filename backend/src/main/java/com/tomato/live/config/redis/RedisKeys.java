package com.tomato.live.config.redis;

/**
 * Centralized Redis keyspace definitions to keep keys consistent across modules
 * and cluster-compatible when sharded by city in future multi-city deployments.
 */
public final class RedisKeys {

    public static final String RIDERS_GEO = "riders:geo";
    public static final String RIDERS_LAST_SEEN = "riders:last_seen";

    private RedisKeys() {}

    public static String riderMeta(String riderId) {
        return "rider:" + riderId + ":meta";
    }

    public static String rateLimit(String scope, String subject) {
        return "rl:" + scope + ":" + subject;
    }

    public static String dispatchLock(String orderId) {
        return "dispatch:lock:" + orderId;
    }

    public static String dispatchRejected(String orderId) {
        return "dispatch:rejected:" + orderId;
    }

    public static String trackingChannel(String orderId) {
        return "track:order:" + orderId;
    }

    public static String menuCache(String restaurantId) {
        return "cache:menu:" + restaurantId;
    }

    public static String sseTicket(String ticket) {
        return "sse:ticket:" + ticket;
    }
}
