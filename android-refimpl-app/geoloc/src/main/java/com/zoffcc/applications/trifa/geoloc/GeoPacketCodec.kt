package com.zoffcc.applications.trifa.geoloc

import java.nio.charset.StandardCharsets

/**
 * Tox custom lossless packet id used by the ToLoShare / TRIfA location feature.
 *
 * IMPORTANT: this number is part of the on-air protocol. Changing it breaks
 * interoperability with ToLoShare and TRIfA for Desktop. It is therefore
 * pinned here and covered by a unit test.
 */
const val GEO_LOSSLESS_PACKET_ID: Int = 183

/**
 * Encoder / decoder for the location wire format shared with ToLoShare.
 *
 * Wire format (UTF-8, first byte is the Tox lossless packet id):
 *
 * ```
 * <183> "TzGeo02:BEGINGEO:<lat>:<lon>:<alt>:<acc>:<ts>:<provider>:<bearing>:<speed>:ENDGEO"
 * ```
 *
 * Three protocol versions exist and all of them are still accepted, because
 * friends may run older clients:
 *
 * | field    | v0 (`TzGeo00`) | v1 (`TzGeo01`) | v2 (`TzGeo02`) |
 * |----------|----------------|----------------|----------------|
 * | lat      | 2              | 2              | 2              |
 * | lon      | 3              | 3              | 3              |
 * | altitude | 4              | 4              | 4              |
 * | accuracy | 5              | 5              | 5              |
 * | timestamp| -              | 6              | 6              |
 * | provider | -              | 7              | 7              |
 * | bearing  | 6              | 8              | 8              |
 * | speed    | -              | -              | 9              |
 *
 * Only v2 is produced, matching the reference implementation.
 *
 * The decoder never throws: hostile or truncated input from a remote peer
 * returns [GeoDecodeResult.Malformed] instead of crashing the Tox callback
 * thread (the legacy implementation parsed with `split(":")` + unchecked
 * `parseDouble`, which is an unauthenticated remote crash vector).
 */
object GeoPacketCodec {

    const val PROTOCOL_V0 = 0
    const val PROTOCOL_V1 = 1
    const val PROTOCOL_V2 = 2

    /** Highest protocol version this build can write. */
    const val PROTOCOL_WRITE = PROTOCOL_V2

    /**
     * Java friendly alias for [GEO_LOSSLESS_PACKET_ID]. Top level constants end
     * up in the synthetic `GeoPacketCodecKt` class, which is awkward to use
     * from the legacy Java code, so the id is also exposed on the object.
     */
    const val PACKET_ID: Int = GEO_LOSSLESS_PACKET_ID

    private const val MAGIC = "TzGeo"
    private const val VERSION_CODE_V0 = "00"
    private const val VERSION_CODE_V1 = "01"
    private const val VERSION_CODE_V2 = "02"
    private const val BEGIN = "BEGINGEO"
    private const val END = "ENDGEO"

    /** Sentinel used on the wire when the device has no bearing. */
    const val INVALID_BEARING = "FFF"

    /** Sentinel used on the wire when the device has no speed. */
    const val INVALID_SPEED = "0.0"

    /**
     * toxcore's TOX_MAX_CUSTOM_PACKET_SIZE is 1373 bytes. Anything larger can
     * not be a legit packet, so it is ignored before parsing.
     */
    const val MAX_PACKET_BYTES = 1373

    private const val MAX_PROVIDER_CHARS = 48

    /** Cheap pre-check so the Tox callback can dispatch without parsing. */
    fun looksLikeGeoPacket(data: ByteArray?, length: Int): Boolean {
        if (data == null || length < 2 || length > MAX_PACKET_BYTES) return false
        if ((data[0].toInt() and 0xFF) != GEO_LOSSLESS_PACKET_ID) return false
        if (length < 1 + MAGIC.length + 2) return false
        return String(data, 1, MAGIC.length, StandardCharsets.UTF_8) == MAGIC
    }

    /**
     * Encodes [position] as a v2 packet, including the leading packet id byte.
     */
    fun encode(position: GeoPosition): ByteArray {
        val text = buildString(128) {
            append(MAGIC)
            append(VERSION_CODE_V2)
            append(':').append(BEGIN)
            append(':').append(position.latitude)
            append(':').append(position.longitude)
            append(':').append(position.altitudeMeters)
            append(':').append(position.accuracyMeters)
            append(':').append(position.timestampMillis)
            append(':').append(sanitizeProvider(position.provider))
            append(':').append(position.bearingDegrees?.toString() ?: INVALID_BEARING)
            append(':').append(position.speedMetersPerSecond?.toString() ?: INVALID_SPEED)
            append(':').append(END)
        }
        val payload = text.toByteArray(StandardCharsets.UTF_8)
        val packet = ByteArray(payload.size + 1)
        packet[0] = GEO_LOSSLESS_PACKET_ID.toByte()
        System.arraycopy(payload, 0, packet, 1, payload.size)
        return packet
    }

    /** Encodes [position] without the leading packet id byte. */
    fun encodePayload(position: GeoPosition): ByteArray {
        val packet = encode(position)
        return packet.copyOfRange(1, packet.size)
    }

    /**
     * Parses a packet that was received in the friend lossless packet callback.
     *
     * @param data raw packet, `data[0]` must be [GEO_LOSSLESS_PACKET_ID]
     * @param length number of valid bytes in [data] (the JNI layer passes a
     *   buffer that can be larger than the payload)
     */
    fun decode(data: ByteArray?, length: Int = data?.size ?: 0): GeoDecodeResult {
        if (data == null || length <= 0) return GeoDecodeResult.Ignored("empty packet")
        if (length > MAX_PACKET_BYTES) return GeoDecodeResult.Ignored("packet too large: $length bytes")
        if (length > data.size) return GeoDecodeResult.Malformed("declared length $length exceeds buffer ${data.size}")
        val packetId = data[0].toInt() and 0xFF
        if (packetId != GEO_LOSSLESS_PACKET_ID) {
            return GeoDecodeResult.Ignored("not a geo packet (id=$packetId)")
        }

        val text = String(data, 1, length - 1, StandardCharsets.UTF_8)
        val fields = text.split(':')

        // Ownership decision first: a packet that is not ours at all is
        // "ignored", while a packet with our magic but broken content is
        // "malformed". Keeping the two apart makes field diagnostics possible.
        val version = when (fields[0]) {
            MAGIC + VERSION_CODE_V0 -> PROTOCOL_V0
            MAGIC + VERSION_CODE_V1 -> PROTOCOL_V1
            MAGIC + VERSION_CODE_V2 -> PROTOCOL_V2
            else -> return GeoDecodeResult.Ignored("unknown protocol magic '${fields[0].take(16)}'")
        }
        if (fields.size < 7) return GeoDecodeResult.Malformed("too few fields: ${fields.size}")
        if (fields[1] != BEGIN) return GeoDecodeResult.Malformed("missing $BEGIN marker")
        if (fields.last() != END) return GeoDecodeResult.Malformed("missing $END marker")

        val required = when (version) {
            PROTOCOL_V0 -> 8 // 0..6 + END
            PROTOCOL_V1 -> 10 // 0..8 + END
            else -> 11 // 0..9 + END
        }
        if (fields.size != required) {
            return GeoDecodeResult.Malformed("v$version expects $required fields, got ${fields.size}")
        }

        val latitude = fields[2].toDoubleOrNull()
            ?: return GeoDecodeResult.Malformed("latitude is not a number")
        val longitude = fields[3].toDoubleOrNull()
            ?: return GeoDecodeResult.Malformed("longitude is not a number")
        val altitude = fields[4].toFloatOrNull()
            ?: return GeoDecodeResult.Malformed("altitude is not a number")
        val accuracy = fields[5].toFloatOrNull()
            ?: return GeoDecodeResult.Malformed("accuracy is not a number")

        if (!GeoPosition.isUsableCoordinate(latitude, longitude)) {
            return GeoDecodeResult.Malformed("coordinate out of range: $latitude,$longitude")
        }
        if (!GeoPosition.isUsableAccuracy(accuracy)) {
            return GeoDecodeResult.Malformed("invalid accuracy: $accuracy")
        }

        val timestampMillis: Long
        val provider: String
        val bearingIndex: Int
        when (version) {
            PROTOCOL_V0 -> {
                timestampMillis = 0L
                provider = GeoPosition.UNKNOWN_PROVIDER
                bearingIndex = 6
            }
            PROTOCOL_V1 -> {
                timestampMillis = fields[6].toLongOrNull()
                    ?: return GeoDecodeResult.Malformed("timestamp is not a number")
                provider = fields[7].ifEmpty { GeoPosition.UNKNOWN_PROVIDER }
                bearingIndex = 8
            }
            else -> {
                timestampMillis = fields[6].toLongOrNull()
                    ?: return GeoDecodeResult.Malformed("timestamp is not a number")
                provider = fields[7].ifEmpty { GeoPosition.UNKNOWN_PROVIDER }
                bearingIndex = 8
            }
        }

        val bearing = parseBearing(fields[bearingIndex])
        val speed = if (version == PROTOCOL_V2) {
            fields[9].toFloatOrNull()
                ?: return GeoDecodeResult.Malformed("speed is not a number")
        } else {
            null
        }

        val position = GeoPosition(
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = altitude,
            accuracyMeters = accuracy,
            timestampMillis = timestampMillis,
            provider = provider,
            bearingDegrees = bearing,
            speedMetersPerSecond = speed,
        )
        return GeoDecodeResult.Success(position, version)
    }

    private fun parseBearing(raw: String): Float? {
        if (raw == INVALID_BEARING || raw.isEmpty()) return null
        val value = raw.toFloatOrNull() ?: return null
        if (!value.isFinite()) return null
        // Bearing is 0..360 degrees (360 == 0, some providers emit it).
        return when {
            value < 0f -> null
            value > 360f -> null
            else -> value
        }
    }

    /**
     * The provider is an operational label ("gps", "network", ...) and must not
     * be able to break the field separator.
     */
    private fun sanitizeProvider(provider: String): String {
        val cleaned = provider
            .replace(':', '_')
            .replace('\n', '_')
            .replace('\r', '_')
            .filter { it.code in 0x20..0x7E }
        return if (cleaned.isEmpty()) GeoPosition.UNKNOWN_PROVIDER else cleaned.take(MAX_PROVIDER_CHARS)
    }
}

/** Result of [GeoPacketCodec.decode]. */
sealed class GeoDecodeResult {

    /** A well formed fix from a peer. */
    data class Success(val position: GeoPosition, val protocolVersion: Int) : GeoDecodeResult()

    /** Not a geo packet, or a packet this build does not want to handle. */
    data class Ignored(val reason: String) : GeoDecodeResult()

    /** A geo packet that a peer sent, but that is broken. */
    data class Malformed(val reason: String) : GeoDecodeResult()
}
