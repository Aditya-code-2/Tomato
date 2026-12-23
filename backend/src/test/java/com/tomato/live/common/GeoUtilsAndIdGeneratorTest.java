package com.tomato.live.common;

import com.tomato.live.common.util.GeoUtils;
import com.tomato.live.common.util.IdGenerator;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GeoUtilsAndIdGeneratorTest {

    @Test
    void uuidV7HasVersion7AndUniqueValues() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String id = IdGenerator.nextId();
            UUID parsed = UUID.fromString(id);
            assertThat(parsed.version()).isEqualTo(7);
            ids.add(id);
        }
        assertThat(ids).hasSize(200);
    }

    @Test
    void randomOffsetNearProducesDistinctPointsWithinBounds() {
        double baseLat = 28.6139;
        double baseLng = 77.2090;
        double minM = 40.0;
        double maxM = 1200.0;

        Set<GeoUtils.LatLng> points = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            GeoUtils.LatLng pt = GeoUtils.randomOffsetNear(baseLat, baseLng, minM, maxM);
            assertThat(GeoUtils.isValidCoordinate(pt.lat(), pt.lng())).isTrue();
            double distanceMeters = GeoUtils.haversineKm(baseLat, baseLng, pt.lat(), pt.lng()) * 1000.0;
            assertThat(distanceMeters).isBetween(minM - 5.0, maxM + 10.0);
            points.add(pt);
        }
        assertThat(points.size()).isGreaterThan(45);
    }

    @Test
    void coordinateValidationRejectsOutOfRange() {
        assertThat(GeoUtils.isValidCoordinate(28.6139, 77.2090)).isTrue();
        assertThat(GeoUtils.isValidCoordinate(91.0, 77.2090)).isFalse();
        assertThat(GeoUtils.isValidCoordinate(28.6139, 181.0)).isFalse();
        assertThat(GeoUtils.isValidCoordinate(Double.NaN, 0.0)).isFalse();
    }
}
