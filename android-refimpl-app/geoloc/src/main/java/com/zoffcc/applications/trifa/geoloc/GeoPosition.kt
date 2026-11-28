package com.zoffcc.applications.trifa.geoloc

/**
 * A single, immutable location fix received from (or produced for) a friend.
 *
 * The values are kept exactly as they travel on the wire so that a fix can be
 * re-encoded without losing information. Use the `hasBearing` / `hasSpeed`
 * accessors: on the wire an absent bearing is encoded as "FFF" and an absent
 * speed as "0.0", therefore the nullable types here are the normalised view.
 */
data class GeoPosition(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Float,
    val accuracyMeters: Float,
    val timestampMillis: Long,
    val provider: String,
    val bearingDegrees: Float?,
    val speedMetersPerSecond: Float?,
) {

    val hasBearing: Boolean get() = bearingDegrees != null

    val hasSpeed: Boolean get() = speedMetersPerSecond != null

    /**
     * A fix is only usable when the coordinate is inside the valid range and
     * not a NaN / infinity (which is what a broken provider returns and what
     * `Double.parseDouble` happily accepts).
     */
    val isUsable: Boolean get() = isUsableCoordinate(latitude, longitude)

    /**
     * Some devices emit (0.0, 0.0) while they have no real fix yet. It is a
     * valid coordinate on earth, so this is only used to de-prioritise such a
     * fix and never to reject it outright.
     */
    val isNullIsland: Boolean
        get() = latitude == 0.0 && longitude == 0.0

    /** Speed in km/h, only valid when [hasSpeed] is true. */
    val speedKmh: Float? get() = speedMetersPerSecond?.let { it * 3.6f }

    companion object {
        const val UNKNOWN_PROVIDER = "unknown"

        fun isUsableCoordinate(latitude: Double, longitude: Double): Boolean =
            latitude.isFinite() && longitude.isFinite() &&
                latitude >= -90.0 && latitude <= 90.0 &&
                longitude >= -180.0 && longitude <= 180.0

        fun isUsableAccuracy(accuracyMeters: Float): Boolean =
            accuracyMeters.isFinite() && accuracyMeters >= 0.0f
    }
}
