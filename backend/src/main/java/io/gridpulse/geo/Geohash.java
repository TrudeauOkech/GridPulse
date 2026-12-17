package io.gridpulse.geo;

import java.util.regex.Pattern;

/**
 * Minimal geohash support. Phones report the area they are in as a geohash cell, never as raw coordinates.
 * At precision 6 a cell is roughly 1.2 km by 0.6 km near the equator, which is small enough to show a
 * neighbourhood and large enough that a single home cannot be picked out.
 */
public final class Geohash {

    public static final int CELL_PRECISION = 6;
    public static final Pattern CELL_PATTERN = Pattern.compile("^[0123456789bcdefghjkmnpqrstuvwxyz]{6}$");

    private static final String BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz";

    private Geohash() {
    }

    public static String encode(double latitude, double longitude, int precision) {
        if (latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Coordinates out of range: " + latitude + ", " + longitude);
        }
        if (precision < 1 || precision > 12) {
            throw new IllegalArgumentException("Precision must be between 1 and 12");
        }
        double minLat = -90, maxLat = 90, minLon = -180, maxLon = 180;
        StringBuilder hash = new StringBuilder(precision);
        boolean evenBit = true;
        int bit = 0;
        int index = 0;
        while (hash.length() < precision) {
            if (evenBit) {
                double mid = (minLon + maxLon) / 2;
                if (longitude >= mid) {
                    index = (index << 1) | 1;
                    minLon = mid;
                } else {
                    index = index << 1;
                    maxLon = mid;
                }
            } else {
                double mid = (minLat + maxLat) / 2;
                if (latitude >= mid) {
                    index = (index << 1) | 1;
                    minLat = mid;
                } else {
                    index = index << 1;
                    maxLat = mid;
                }
            }
            evenBit = !evenBit;
            if (++bit == 5) {
                hash.append(BASE32.charAt(index));
                bit = 0;
                index = 0;
            }
        }
        return hash.toString();
    }

    public static Bounds bounds(String geohash) {
        if (geohash == null || geohash.isEmpty()) {
            throw new IllegalArgumentException("Geohash must not be empty");
        }
        double minLat = -90, maxLat = 90, minLon = -180, maxLon = 180;
        boolean evenBit = true;
        for (char c : geohash.toLowerCase().toCharArray()) {
            int value = BASE32.indexOf(c);
            if (value < 0) {
                throw new IllegalArgumentException("Invalid geohash character '" + c + "' in " + geohash);
            }
            for (int n = 4; n >= 0; n--) {
                int bitN = (value >> n) & 1;
                if (evenBit) {
                    double mid = (minLon + maxLon) / 2;
                    if (bitN == 1) {
                        minLon = mid;
                    } else {
                        maxLon = mid;
                    }
                } else {
                    double mid = (minLat + maxLat) / 2;
                    if (bitN == 1) {
                        minLat = mid;
                    } else {
                        maxLat = mid;
                    }
                }
                evenBit = !evenBit;
            }
        }
        return new Bounds(minLat, minLon, maxLat, maxLon);
    }

    public static boolean isValidCell(String cell) {
        return cell != null && CELL_PATTERN.matcher(cell).matches();
    }

    public record Bounds(double south, double west, double north, double east) {

        public double centerLatitude() {
            return (south + north) / 2;
        }

        public double centerLongitude() {
            return (west + east) / 2;
        }
    }
}
