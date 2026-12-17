package io.gridpulse.android

import org.junit.Assert.assertEquals
import org.junit.Test

class GeohashTest {

    @Test
    fun matchesReferenceValue() {
        assertEquals("u4pruydqqvj", Geohash.encode(57.64911, 10.40744, 11))
    }

    @Test
    fun matchesTheBackendForNairobi() {
        // Same value the backend and simulator produce, so phones and server agree on cells.
        assertEquals("kzf0tv", Geohash.encode(-1.2864, 36.8172))
    }
}
