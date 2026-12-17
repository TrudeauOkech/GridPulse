package io.gridpulse.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class GeohashTest {

    @Test
    void encodesKnownReferencePoint() {
        // Reference value from the original geohash.org description.
        assertThat(Geohash.encode(57.64911, 10.40744, 11)).isEqualTo("u4pruydqqvj");
    }

    @Test
    void encodesNairobiAtCellPrecision() {
        String cell = Geohash.encode(-1.2864, 36.8172, Geohash.CELL_PRECISION);
        assertThat(cell).hasSize(6);
        assertThat(Geohash.isValidCell(cell)).isTrue();
    }

    @Test
    void boundsContainTheEncodedPoint() {
        double lat = -1.2921;
        double lon = 36.8219;
        Geohash.Bounds bounds = Geohash.bounds(Geohash.encode(lat, lon, 6));
        assertThat(lat).isBetween(bounds.south(), bounds.north());
        assertThat(lon).isBetween(bounds.west(), bounds.east());
        assertThat(bounds.north() - bounds.south()).isCloseTo(0.0055, within(0.0001));
        assertThat(bounds.east() - bounds.west()).isCloseTo(0.011, within(0.0001));
    }

    @Test
    void rejectsInvalidInput() {
        assertThat(Geohash.isValidCell("kzf0q")).isFalse();
        assertThat(Geohash.isValidCell("kzf0qa")).isFalse(); // 'a' is not in the geohash alphabet
        assertThat(Geohash.isValidCell(null)).isFalse();
        assertThatThrownBy(() -> Geohash.encode(91, 0, 6)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Geohash.bounds("abc")).isInstanceOf(IllegalArgumentException.class);
    }
}
