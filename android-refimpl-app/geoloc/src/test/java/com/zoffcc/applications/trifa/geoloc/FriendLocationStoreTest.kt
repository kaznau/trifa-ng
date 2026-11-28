package com.zoffcc.applications.trifa.geoloc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FriendLocationStoreTest {

    private fun pos(lat: Double, lon: Double, ts: Long) = GeoPosition(
        latitude = lat,
        longitude = lon,
        altitudeMeters = 0f,
        accuracyMeters = 5f,
        timestampMillis = ts,
        provider = "gps",
        bearingDegrees = null,
        speedMetersPerSecond = null,
    )

    @Test
    fun acceptsFirstFixAndKeepsIt() {
        val store = FriendLocationStore()
        assertEquals(FriendLocationStore.UpdateResult.ACCEPTED, store.update("AA", pos(1.0, 2.0, 100)))
        assertEquals(1.0, store.latest("AA")!!.latitude, 0.0)
        assertEquals(1, store.trackedFriendCount())
    }

    @Test
    fun newerFixReplacesNewerOneAndOlderIsRejected() {
        val store = FriendLocationStore()
        store.update("AA", pos(1.0, 2.0, 100))
        assertEquals(FriendLocationStore.UpdateResult.ACCEPTED, store.update("AA", pos(3.0, 4.0, 200)))
        assertEquals(3.0, store.latest("AA")!!.latitude, 0.0)

        // A delayed packet from before the last one must not move the friend back.
        assertEquals(FriendLocationStore.UpdateResult.OUT_OF_ORDER, store.update("AA", pos(9.0, 9.0, 150)))
        assertEquals(3.0, store.latest("AA")!!.latitude, 0.0)
    }

    @Test
    fun identicalTimestampIsDuplicate() {
        val store = FriendLocationStore()
        store.update("AA", pos(1.0, 2.0, 100))
        assertEquals(FriendLocationStore.UpdateResult.DUPLICATE, store.update("AA", pos(1.5, 2.5, 100)))
    }

    @Test
    fun unusableFixesAreRejected() {
        val store = FriendLocationStore()
        assertEquals(FriendLocationStore.UpdateResult.NOT_USABLE, store.update("AA", pos(91.0, 2.0, 100)))
        assertEquals(FriendLocationStore.UpdateResult.NOT_USABLE, store.update("AA", pos(Double.NaN, 2.0, 100)))
        assertEquals(FriendLocationStore.UpdateResult.NOT_USABLE, store.update("", pos(1.0, 2.0, 100)))
        assertEquals(0, store.trackedFriendCount())
    }

    @Test
    fun trailIsBounded() {
        val store = FriendLocationStore(maxTrailPoints = 8)
        repeat(100) { i -> store.update("AA", pos(1.0 + i * 0.001, 2.0, 100L + i)) }
        val trail = store.trail("AA")
        assertEquals(8, trail.size)
        // The newest points are kept, in order.
        assertEquals(92.0, trail.first().timestampMillis.toDouble() - 100.0, 0.0)
        assertEquals(199L, trail.last().timestampMillis)
    }

    @Test
    fun friendsAreIsolated() {
        val store = FriendLocationStore()
        store.update("AA", pos(1.0, 2.0, 100))
        store.update("BB", pos(3.0, 4.0, 100))
        assertEquals(2, store.trackedFriendCount())
        store.removeFriend("AA")
        assertNull(store.latest("AA"))
        assertEquals(3.0, store.latest("BB")!!.latitude, 0.0)
        store.clear()
        assertEquals(0, store.trackedFriendCount())
    }

    @Test
    fun snapshotIsADefensiveCopy() {
        val store = FriendLocationStore()
        store.update("AA", pos(1.0, 2.0, 100))
        val snapshot = store.latestSnapshot()
        store.update("AA", pos(2.0, 2.0, 200))
        assertEquals(1.0, snapshot["AA"]!!.latitude, 0.0)
        assertEquals(2.0, store.latest("AA")!!.latitude, 0.0)
    }

    @Test
    fun packetActivityIsTrackedSeparatelyFromThePosition() {
        val store = FriendLocationStore()
        store.markPacketReceived("AA", 1_000)
        assertEquals(500L, store.millisSinceLastPacket("AA", 1_500))
        assertNull(store.millisSinceLastPacket("BB", 1_500))
    }

    @Test
    fun concurrentUpdatesDoNotCorruptState() {
        val store = FriendLocationStore()
        val threads = (0 until 8).map { t ->
            Thread {
                repeat(500) { i ->
                    store.update("friend$t", pos(1.0, 2.0, (i + 1).toLong()))
                    store.latestSnapshot()
                    store.trail("friend$t")
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(8, store.trackedFriendCount())
        assertEquals(500L, store.latest("friend0")!!.timestampMillis)
        assertTrue(store.latest("friend7") != null)
    }
}
