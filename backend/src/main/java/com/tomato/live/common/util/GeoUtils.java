package com.tomato.live.common.util;

import java.util.concurrent.ThreadLocalRandom;

public final class GeoUtils {

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private GeoUtils() {}

    public static boolean isValidLatitude(double lat) {
        return Double.isFinite(lat) && lat >= -90.0 && lat <= 90.0;
    }

    public static boolean isValidLongitude(double lng) {
        return Double.isFinite(lng) && lng >= -180.0 && lng <= 180.0;
    }

    public static boolean isValidCoordinate(double lat, double lng) {
        return isValidLatitude(lat) && isValidLongitude(lng);
    }

    public static double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return (EARTH_RADIUS_METERS * c) / 1000.0;
    }

    /**
     * Generates a uniformly distributed random point around (baseLat, baseLng)
     * in the annulus [minMeters, maxMeters] for evaluation rider seeding.
     */
    public static LatLng randomOffsetNear(double baseLat, double baseLng, double minMeters, double maxMeters) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double min = Math.max(0.0, minMeters);
        double max = Math.max(min + 1.0, maxMeters);

        double bearing = rng.nextDouble(0.0, 2.0 * Math.PI);
        // sqrt distribution avoids clustering near the center
        double u = rng.nextDouble();
        double distanceMeters = Math.sqrt(u * (max * max - min * min) + min * min);

        double deltaLat = (distanceMeters * Math.cos(bearing)) / EARTH_RADIUS_METERS * (180.0 / Math.PI);
        double cosLat = Math.max(0.01, Math.cos(Math.toRadians(baseLat)));
        double deltaLng = (distanceMeters * Math.sin(bearing)) / (EARTH_RADIUS_METERS * cosLat) * (180.0 / Math.PI);

        double lat = clamp(baseLat + deltaLat, -85.0, 85.0);
        double lng = normalizeLng(baseLng + deltaLng);
        return new LatLng(round6(lat), round6(lng));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double normalizeLng(double lng) {
        double normalized = ((lng + 180.0) % 360.0 + 360.0) % 360.0 - 180.0;
        return normalized;
    }

    private static double round6(double v) {
        return Math.round(v * 1_000_000.0) / 1_000_000.0;
    }

    public record LatLng(double lat, double lng) {}
}
