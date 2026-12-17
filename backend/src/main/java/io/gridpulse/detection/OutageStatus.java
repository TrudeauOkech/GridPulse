package io.gridpulse.detection;

public enum OutageStatus {
    /** Nothing unusual in the cell. */
    NONE,
    /** At least one phone with a strong signal lost power. Could still be a single home. */
    SUSPECTED,
    /** Several phones lost power within a short burst. Treated as an area outage. */
    CONFIRMED
}
