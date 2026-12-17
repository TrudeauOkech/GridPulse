package io.gridpulse.android

/** Turns a location into a coarse area code. The exact coordinates never leave the phone. */
object Geohash {

    const val CELL_PRECISION = 6
    private const val BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz"

    fun encode(latitude: Double, longitude: Double, precision: Int = CELL_PRECISION): String {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Coordinates out of range" }
        var minLat = -90.0
        var maxLat = 90.0
        var minLon = -180.0
        var maxLon = 180.0
        val hash = StringBuilder(precision)
        var evenBit = true
        var bit = 0
        var index = 0
        while (hash.length < precision) {
            if (evenBit) {
                val mid = (minLon + maxLon) / 2
                if (longitude >= mid) {
                    index = index * 2 + 1
                    minLon = mid
                } else {
                    index *= 2
                    maxLon = mid
                }
            } else {
                val mid = (minLat + maxLat) / 2
                if (latitude >= mid) {
                    index = index * 2 + 1
                    minLat = mid
                } else {
                    index *= 2
                    maxLat = mid
                }
            }
            evenBit = !evenBit
            if (++bit == 5) {
                hash.append(BASE32[index])
                bit = 0
                index = 0
            }
        }
        return hash.toString()
    }
}
