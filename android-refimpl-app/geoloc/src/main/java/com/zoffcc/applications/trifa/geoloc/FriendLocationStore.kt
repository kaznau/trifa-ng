package com.zoffcc.applications.trifa.geoloc

import java.util.concurrent.ConcurrentHashMap

/**
 * Thread safe store of the last known position and a bounded trail per friend.
 *
 * The Tox callbacks arrive on a native thread while the map reads on the UI
 * thread, so every access is synchronised. The legacy implementation used a
 * plain `HashMap` from several threads, which is a data corruption and
 * `ConcurrentModificationException` source.
 *
 * Trails are bounded ([maxTrailPoints]) to keep memory constant regardless of
 * how long a friend shares their position.
 */
class FriendLocationStore(private val maxTrailPoints: Int = DEFAULT_MAX_TRAIL_POINTS) {

    private val lock = Any()
    private val latestByFriend = HashMap<String, GeoPosition>(32)
    private val trailsByFriend = HashMap<String, ArrayDeque<GeoPosition>>(32)

    /**
     * Applies an incoming fix.
     *
     * Out of order fixes (older timestamp, e.g. delayed packets after a
     * reconnect) never overwrite a newer one, but they are also not lost when
     * the trail is being built.
     */
    fun update(friendPubkey: String, position: GeoPosition): UpdateResult {
        if (friendPubkey.isEmpty()) return UpdateResult.NOT_USABLE
        if (!position.isUsable || !GeoPosition.isUsableAccuracy(position.accuracyMeters)) {
            return UpdateResult.NOT_USABLE
        }
        synchronized(lock) {
            val previous = latestByFriend[friendPubkey]
            if (previous != null && position.timestampMillis <= previous.timestampMillis) {
                return if (position.timestampMillis == previous.timestampMillis) {
                    UpdateResult.DUPLICATE
                } else {
                    UpdateResult.OUT_OF_ORDER
                }
            }
            latestByFriend[friendPubkey] = position
            val trail = trailsByFriend.getOrPut(friendPubkey) { ArrayDeque(maxTrailPoints + 1) }
            val last = trail.lastOrNull()
            if (last == null || position.timestampMillis >= last.timestampMillis) {
                trail.addLast(position)
            }
            while (trail.size > maxTrailPoints) {
                trail.removeFirst()
            }
            return UpdateResult.ACCEPTED
        }
    }

    fun latest(friendPubkey: String): GeoPosition? = synchronized(lock) {
        latestByFriend[friendPubkey]
    }

    /** Copy of the current state, safe to iterate outside the lock. */
    fun latestSnapshot(): Map<String, GeoPosition> = synchronized(lock) {
        HashMap(latestByFriend)
    }

    fun trail(friendPubkey: String): List<GeoPosition> = synchronized(lock) {
        trailsByFriend[friendPubkey]?.toList() ?: emptyList()
    }

    fun removeFriend(friendPubkey: String) = synchronized(lock) {
        latestByFriend.remove(friendPubkey)
        trailsByFriend.remove(friendPubkey)
        Unit
    }

    /** Drops all state, e.g. when location sharing is switched off completely. */
    fun clear() = synchronized(lock) {
        latestByFriend.clear()
        trailsByFriend.clear()
        Unit
    }

    fun trackedFriendCount(): Int = synchronized(lock) { latestByFriend.size }

    /** In memory cache of "incoming fix" activity, used for the map badges. */
    private val lastPacketAt = ConcurrentHashMap<String, Long>()

    fun markPacketReceived(friendPubkey: String, wallClockMillis: Long) {
        lastPacketAt[friendPubkey] = wallClockMillis
    }

    fun millisSinceLastPacket(friendPubkey: String, nowMillis: Long): Long? =
        lastPacketAt[friendPubkey]?.let { nowMillis - it }

    enum class UpdateResult {
        ACCEPTED,
        DUPLICATE,
        OUT_OF_ORDER,
        NOT_USABLE,
    }

    companion object {
        const val DEFAULT_MAX_TRAIL_POINTS = 512
    }
}
