package com.zoffcc.applications.trifa.geoloc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import kotlin.random.Random

/**
 * Wire format tests. The fixtures are real payloads produced by the reference
 * implementation (ToLoShare CaptureService.getGeoMsg_proto_v2), so a green run
 * here is evidence of interoperability, not only of self consistency.
 */
class GeoPacketCodecTest {

    private fun packetOf(text: String): ByteArray {
        val payload = text.toByteArray(StandardCharsets.UTF_8)
        val packet = ByteArray(payload.size + 1)
        packet[0] = GEO_LOSSLESS_PACKET_ID.toByte()
        System.arraycopy(payload, 0, packet, 1, payload.size)
        return packet
    }

    private fun samplePosition() = GeoPosition(
        latitude = 52.520008,
        longitude = 13.404954,
        altitudeMeters = 34.5f,
        accuracyMeters = 12.0f,
        timestampMillis = 1_700_000_000_000L,
        provider = "gps",
        bearingDegrees = 90.0f,
        speedMetersPerSecond = 1.5f,
    )

    @Test
    fun packetIdIsPartOfTheOnAirContract() {
        // Changing this breaks interoperability with ToLoShare / TRIfA desktop.
        assertEquals(183, GEO_LOSSLESS_PACKET_ID)
        assertEquals(183, GeoPacketCodec.encode(samplePosition())[0].toInt() and 0xFF)
    }

    @Test
    fun encodeMatchesReferenceWireFormat() {
        val raw = String(GeoPacketCodec.encode(samplePosition()), StandardCharsets.UTF_8)
        // first char is the packet id byte, rendered as the latin1 char 0xB7
        assertEquals(
            "TzGeo02:BEGINGEO:52.520008:13.404954:34.5:12.0:1700000000000:gps:90.0:1.5:ENDGEO",
            raw.substring(1),
        )
    }

    @Test
    fun roundTripPreservesEveryField() {
        val decoded = GeoPacketCodec.decode(GeoPacketCodec.encode(samplePosition()))
        assertTrue(decoded is GeoDecodeResult.Success)
        val success = decoded as GeoDecodeResult.Success
        assertEquals(GeoPacketCodec.PROTOCOL_V2, success.protocolVersion)
        assertEquals(samplePosition(), success.position)
    }

    @Test
    fun decodesReferenceV2Packet() {
        val packet = packetOf(
            "TzGeo02:BEGINGEO:52.52:13.405:34.5:12.0:1700000000000:gps:90.0:1.5:ENDGEO",
        )
        val decoded = GeoPacketCodec.decode(packet, packet.size) as GeoDecodeResult.Success
        assertEquals(52.52, decoded.position.latitude, 0.0)
        assertEquals(13.405, decoded.position.longitude, 0.0)
        assertEquals(1_700_000_000_000L, decoded.position.timestampMillis)
        assertEquals("gps", decoded.position.provider)
        assertEquals(90.0f, decoded.position.bearingDegrees!!, 0.0f)
        assertEquals(1.5f, decoded.position.speedMetersPerSecond!!, 0.0f)
    }

    @Test
    fun decodesLegacyV1PacketWithoutSpeed() {
        val packet = packetOf(
            "TzGeo01:BEGINGEO:48.1:11.5:0.0:8.0:1690000000000:network:180.0:ENDGEO",
        )
        val decoded = GeoPacketCodec.decode(packet) as GeoDecodeResult.Success
        assertEquals(GeoPacketCodec.PROTOCOL_V1, decoded.protocolVersion)
        assertEquals("network", decoded.position.provider)
        assertEquals(180.0f, decoded.position.bearingDegrees!!, 0.0f)
        assertNull(decoded.position.speedMetersPerSecond)
    }

    @Test
    fun decodesLegacyV0PacketWithoutTimestampOrProvider() {
        val packet = packetOf("TzGeo00:BEGINGEO:1.0:2.0:0.0:5.0:FFF:ENDGEO")
        val decoded = GeoPacketCodec.decode(packet) as GeoDecodeResult.Success
        assertEquals(GeoPacketCodec.PROTOCOL_V0, decoded.protocolVersion)
        assertEquals(0L, decoded.position.timestampMillis)
        assertEquals(GeoPosition.UNKNOWN_PROVIDER, decoded.position.provider)
        assertNull(decoded.position.bearingDegrees)
    }

    @Test
    fun handlesNullBearingAndSpeedSentinels() {
        // A missing bearing has a real sentinel ("FFF") and decodes to null.
        // A missing speed has no sentinel on the wire (the reference
        // implementation writes "0.0"), so "no speed" and "standing still"
        // are indistinguishable by design - this test pins that behaviour.
        val position = samplePosition().copy(bearingDegrees = null, speedMetersPerSecond = null)
        val decoded = GeoPacketCodec.decode(GeoPacketCodec.encode(position)) as GeoDecodeResult.Success
        assertNull(decoded.position.bearingDegrees)
        assertFalse(decoded.position.hasBearing)
        assertEquals(0.0f, decoded.position.speedMetersPerSecond!!, 0.0f)
    }

    @Test
    fun providerCannotBreakTheFieldSeparator() {
        val hostile = samplePosition().copy(provider = "gps:1:2:3\nENDGEO")
        val packet = GeoPacketCodec.encode(hostile)
        val text = String(packet, 1, packet.size - 1, StandardCharsets.UTF_8)
        assertEquals(11, text.split(':').size)
        val decoded = GeoPacketCodec.decode(packet) as GeoDecodeResult.Success
        assertFalse(decoded.position.provider.contains(':'))
        assertFalse(decoded.position.provider.contains('\n'))
    }

    @Test
    fun ignoresPacketsThatAreNotGeolocation() {
        assertTrue(GeoPacketCodec.decode(ByteArray(0)) is GeoDecodeResult.Ignored)
        assertTrue(GeoPacketCodec.decode(byteArrayOf(42, 43)) is GeoDecodeResult.Ignored)
        val foreign = packetOf("SOMETHING:ELSE:ENTIRELY:ENDGEO")
        assertTrue(GeoPacketCodec.decode(foreign) is GeoDecodeResult.Ignored)
        // A ToxProxy control packet must not be touched by the geo decoder.
        val proxyControl = packetOf("TzGeo99:BEGINGEO:1:2:ENDGEO")
        assertTrue(GeoPacketCodec.decode(proxyControl) is GeoDecodeResult.Ignored)
    }

    @Test
    fun rejectsOutOfRangeAndNonFiniteCoordinates() {
        val cases = listOf(
            "TzGeo02:BEGINGEO:91.0:0.0:0.0:1.0:1:gps:FFF:0.0:ENDGEO",
            "TzGeo02:BEGINGEO:-91.0:0.0:0.0:1.0:1:gps:FFF:0.0:ENDGEO",
            "TzGeo02:BEGINGEO:0.0:181.0:0.0:1.0:1:gps:FFF:0.0:ENDGEO",
            "TzGeo02:BEGINGEO:0.0:-181.0:0.0:1.0:1:gps:FFF:0.0:ENDGEO",
            "TzGeo02:BEGINGEO:NaN:0.0:0.0:1.0:1:gps:FFF:0.0:ENDGEO",
            "TzGeo02:BEGINGEO:Infinity:0.0:0.0:1.0:1:gps:FFF:0.0:ENDGEO",
            "TzGeo02:BEGINGEO:10.0:10.0:0.0:-1.0:1:gps:FFF:0.0:ENDGEO",
        )
        cases.forEach { text ->
            val result = GeoPacketCodec.decode(packetOf(text))
            assertTrue("expected Malformed for $text but got $result", result is GeoDecodeResult.Malformed)
        }
    }

    @Test
    fun rejectsStructurallyBrokenPackets() {
        val broken = listOf(
            "TzGeo02:BEGINGEO:1.0:2.0:0.0:1.0:1:gps:FFF:0.0", // no ENDGEO
            "TzGeo02:NOTBEGIN:1.0:2.0:0.0:1.0:1:gps:FFF:0.0:ENDGEO",
            "TzGeo02:BEGINGEO:1.0:2.0:ENDGEO",
            "TzGeo02:BEGINGEO:one:two:0.0:1.0:1:gps:FFF:0.0:ENDGEO",
            "TzGeo02:BEGINGEO:1.0:2.0:0.0:1.0:notanumber:gps:FFF:0.0:ENDGEO",
            "TzGeo02:BEGINGEO:1.0:2.0:0.0:1.0:1:gps:FFF:0.0:ENDGEO:extra",
        )
        broken.forEach { text ->
            val result = GeoPacketCodec.decode(packetOf(text))
            assertTrue("expected Malformed for $text but got $result", result is GeoDecodeResult.Malformed)
        }
    }

    @Test
    fun truncatedPacketsNeverThrow() {
        val full = GeoPacketCodec.encode(samplePosition())
        for (length in 0 until full.size) {
            val partial = full.copyOfRange(0, length)
            // Must not throw, whatever the truncation point is.
            GeoPacketCodec.decode(partial, partial.size)
        }
    }

    @Test
    fun randomGarbageNeverThrows() {
        val random = Random(20261127)
        repeat(2_000) {
            val size = random.nextInt(0, 200)
            val bytes = ByteArray(size).also { arr -> random.nextBytes(arr) }
            // Force the geo packet id on a slice of the samples so the parser is really reached.
            if (size > 0 && it % 2 == 0) bytes[0] = GEO_LOSSLESS_PACKET_ID.toByte()
            GeoPacketCodec.decode(bytes, size)
        }
    }

    @Test
    fun honoursTheLengthArgument() {
        // The JNI layer can hand over a buffer that is larger than the payload.
        val packet = GeoPacketCodec.encode(samplePosition())
        val padded = packet + ByteArray(64) { 0x7A }
        val decoded = GeoPacketCodec.decode(padded, packet.size) as GeoDecodeResult.Success
        assertEquals(samplePosition(), decoded.position)
    }

    @Test
    fun declaredLengthBeyondBufferIsMalformed() {
        val packet = GeoPacketCodec.encode(samplePosition())
        val result = GeoPacketCodec.decode(packet, packet.size + 10)
        assertTrue(result is GeoDecodeResult.Malformed)
    }

    @Test
    fun oversizedPacketIsIgnoredBeforeParsing() {
        val huge = ByteArray(GeoPacketCodec.MAX_PACKET_BYTES + 1)
        huge[0] = GEO_LOSSLESS_PACKET_ID.toByte()
        assertTrue(GeoPacketCodec.decode(huge) is GeoDecodeResult.Ignored)
    }

    @Test
    fun looksLikeGeoPacketIsACheapGate() {
        val valid = GeoPacketCodec.encode(samplePosition())
        assertTrue(GeoPacketCodec.looksLikeGeoPacket(valid, valid.size))
        assertFalse(GeoPacketCodec.looksLikeGeoPacket(null, 0))
        assertFalse(GeoPacketCodec.looksLikeGeoPacket(byteArrayOf(1, 2, 3), 3))
    }
}
