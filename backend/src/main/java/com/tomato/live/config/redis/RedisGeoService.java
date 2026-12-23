package com.tomato.live.config.redis;

import com.tomato.live.common.config.TomatoProperties;
import com.tomato.live.common.util.GeoUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Manages hot rider coordinates and presence state in Redis GEO + Hashes.
 * Keeps high-frequency GPS updates completely out of MySQL.
 */
@Service
public class RedisGeoService {

    private static final Logger log = LoggerFactory.getLogger(RedisGeoService.class);

    public static final String FIELD_LAT = "lat";
    public static final String FIELD_LNG = "lng";
    public static final String FIELD_TS = "ts";
    public static final String FIELD_ONLINE = "online";
    public static final String FIELD_CAPACITY = "cap";
    public static final String FIELD_SOURCE = "source";

    private final StringRedisTemplate redis;
    private final TomatoProperties properties;
    private final Clock clock;

    public RedisGeoService(StringRedisTemplate redis, TomatoProperties properties, Clock clock) {
        this.redis = redis;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Records a live GPS update or evaluation seed in Redis GEO, presence hash,
     * and last-seen sorted set. Preserves the 60-second stale-location rule.
     */
    public void updateRiderLocation(String riderId,
                                    double lat,
                                    double lng,
                                    int capacity,
                                    Instant timestamp,
                                    String source) {
        if (!GeoUtils.isValidCoordinate(lat, lng)) {
            throw new IllegalArgumentException("Invalid coordinates: lat=" + lat + ", lng=" + lng);
        }

        long epochMs = timestamp.toEpochMilli();
        // Redis Point takes (longitude, latitude)
        redis.opsForGeo().add(RedisKeys.RIDERS_GEO, new Point(lng, lat), riderId);

        String metaKey = RedisKeys.riderMeta(riderId);
        Map<String, String> meta = new HashMap<>();
        meta.put(FIELD_LAT, String.valueOf(lat));
        meta.put(FIELD_LNG, String.valueOf(lng));
        meta.put(FIELD_TS, String.valueOf(epochMs));
        meta.put(FIELD_ONLINE, "true");
        meta.put(FIELD_CAPACITY, String.valueOf(capacity));
        meta.put(FIELD_SOURCE, source);
        redis.opsForHash().putAll(metaKey, meta);

        Duration ttl = Duration.ofSeconds(Math.max(properties.rider().staleSeconds() + 30,
                properties.rider().presenceTtlSeconds()));
        redis.expire(metaKey, ttl);

        redis.opsForZSet().add(RedisKeys.RIDERS_LAST_SEEN, riderId, epochMs);
    }

    public void markRiderOffline(String riderId) {
        redis.opsForGeo().remove(RedisKeys.RIDERS_GEO, riderId);
        redis.opsForZSet().remove(RedisKeys.RIDERS_LAST_SEEN, riderId);
        redis.delete(RedisKeys.riderMeta(riderId));
        log.debug("Marked rider {} offline in Redis", riderId);
    }

    /**
     * Evicts all riders silent for longer than staleSeconds (default 60s).
     * Uses riders:last_seen sorted set for O(log N + M) sweep.
     */
    public int evictStaleRiders() {
        long cutoffEpochMs = clock.millis() - (properties.rider().staleSeconds() * 1000L);
        Set<String> staleIds = redis.opsForZSet().rangeByScore(RedisKeys.RIDERS_LAST_SEEN, Double.NEGATIVE_INFINITY, cutoffEpochMs);
        if (staleIds == null || staleIds.isEmpty()) {
            return 0;
        }
        String[] idArray = staleIds.toArray(new String[0]);
        redis.opsForGeo().remove(RedisKeys.RIDERS_GEO, idArray);
        redis.opsForZSet().remove(RedisKeys.RIDERS_LAST_SEEN, (Object[]) idArray);
        List<String> metaKeys = staleIds.stream().map(RedisKeys::riderMeta).toList();
        redis.delete(metaKeys);
        log.info("Evicted {} stale riders silent past {}s cutoff", staleIds.size(), properties.rider().staleSeconds());
        return staleIds.size();
    }

    /**
     * Searches expanding radius tiers (e.g. 2km -> 4km -> 7km -> 10km -> 15km)
     * and returns the first non-empty set of fresh online riders.
     */
    public ExpandingSearchResult findNearbyExpanding(double centerLat,
                                                     double centerLng,
                                                     List<Double> radiusTiersKm,
                                                     int limit) {
        for (double radiusKm : radiusTiersKm) {
            List<NearbyRider> found = findNearbyFreshRiders(centerLat, centerLng, radiusKm, limit);
            if (!found.isEmpty()) {
                return new ExpandingSearchResult(radiusKm, found);
            }
        }
        double maxTier = radiusTiersKm.isEmpty() ? 0.0 : radiusTiersKm.get(radiusTiersKm.size() - 1);
        return new ExpandingSearchResult(maxTier, List.of());
    }

    public Long getLastSeenTimestampMs(String riderId) {
        Object val = redis.opsForHash().get(RedisKeys.riderMeta(riderId), FIELD_TS);
        if (val == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(val));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public Integer getCachedCapacity(String riderId) {
        Object val = redis.opsForHash().get(RedisKeys.riderMeta(riderId), FIELD_CAPACITY);
        if (val == null) {
            return null;
        }
        try {
            return Integer.parseInt(String.valueOf(val));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public long countActiveGeoRiders() {
        Long size = redis.opsForZSet().zCard(RedisKeys.RIDERS_GEO);
        return size != null ? size : 0L;
    }

    /**
     * Returns fresh riders in the requested radius (filtering out any riders silent >60s).
     */

    public Optional<RiderPresenceSnapshot> getRiderPresence(String riderId) {
        Map<Object, Object> raw = redis.opsForHash().entries(RedisKeys.riderMeta(riderId));
        if (raw == null || raw.isEmpty()) {
            return Optional.empty();
        }
        try {
            double lat = Double.parseDouble(String.valueOf(raw.get(FIELD_LAT)));
            double lng = Double.parseDouble(String.valueOf(raw.get(FIELD_LNG)));
            long ts = Long.parseLong(String.valueOf(raw.get(FIELD_TS)));
            boolean online = Boolean.parseBoolean(String.valueOf(raw.getOrDefault(FIELD_ONLINE, "false")));
            int cap = Integer.parseInt(String.valueOf(raw.getOrDefault(FIELD_CAPACITY, "2")));
            String source = String.valueOf(raw.getOrDefault(FIELD_SOURCE, "GPS"));
            boolean fresh = isFresh(ts);
            return Optional.of(new RiderPresenceSnapshot(riderId, lat, lng, Instant.ofEpochMilli(ts), online && fresh, fresh, cap, source));
        } catch (RuntimeException ex) {
            log.warn("Corrupt presence hash for rider {}: {}", riderId, ex.getMessage());
            return Optional.empty();
        }
    }

    public boolean isFresh(long timestampEpochMs) {
        long staleCutoffMs = properties.rider().staleSeconds() * 1000L;
        long ageMs = clock.millis() - timestampEpochMs;
        return ageMs >= -30_000L && ageMs <= staleCutoffMs;
    }

    public List<NearbyRider> findNearbyFreshRiders(double centerLat, double centerLng, double radiusKm, int limit) {
        Circle area = new Circle(new Point(centerLng, centerLat), new Distance(radiusKm, Metrics.KILOMETERS));
        RedisGeoCommands.GeoRadiusCommandArgs args = RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs()
                .includeDistance()
                .includeCoordinates()
                .sortAscending()
                .limit(limit);

        GeoResults<RedisGeoCommands.GeoLocation<String>> results = redis.opsForGeo().radius(RedisKeys.RIDERS_GEO, area, args);
        if (results == null) {
            return List.of();
        }

        List<NearbyRider> freshRiders = new ArrayList<>();
        for (GeoResult<RedisGeoCommands.GeoLocation<String>> result : results) {
            String riderId = result.getContent().getName();
            Optional<RiderPresenceSnapshot> presence = getRiderPresence(riderId);
            if (presence.isPresent() && presence.get().online()) {
                double distKm = result.getDistance() != null ? result.getDistance().getValue() : 0.0;
                freshRiders.add(new NearbyRider(riderId, distKm, presence.get()));
            }
        }
        return freshRiders;
    }

    public record RiderPresenceSnapshot(
            String riderId,
            double lat,
            double lng,
            Instant lastSeenAt,
            boolean online,
            boolean fresh,
            int capacity,
            String source
    ) {}

    public record NearbyRider(
            String riderId,
            double distanceKm,
            RiderPresenceSnapshot presence
    ) {}

    public record ExpandingSearchResult(
            double matchedRadiusKm,
            List<NearbyRider> riders
    ) {}
}
