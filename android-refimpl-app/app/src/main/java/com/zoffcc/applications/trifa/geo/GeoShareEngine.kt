package com.zoffcc.applications.trifa.geo

import android.content.Context
import android.util.Log
import com.zoffcc.applications.trifa.HelperFriend
import com.zoffcc.applications.trifa.MainActivity
import com.zoffcc.applications.trifa.geoloc.FriendLocationStore
import com.zoffcc.applications.trifa.geoloc.GeoDecodeResult
import com.zoffcc.applications.trifa.geoloc.GeoPacketCodec
import com.zoffcc.applications.trifa.geoloc.GeoPosition
import com.zoffcc.applications.trifa.geoloc.GeoSharePolicy
import com.zoffcc.applications.trifa.geoloc.SharedPrefsGeoSharePolicy
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Adapter between the pure geolocation core ([com.zoffcc.applications.trifa.geoloc])
 * and the legacy Tox JNI statics of this app.
 *
 * This is the *only* place where location code touches `MainActivity`. Keeping
 * the JNI access behind this one object is what makes the protocol and the
 * state handling unit testable, and it keeps the unauthenticated remote input
 * path (a friend sending us bytes) on a code path that never throws.
 */
object GeoShareEngine {

    private const val TAG = "trifa.GeoShare"

    /** Process wide state: last fix per friend + bounded trails. */
    private val store = FriendLocationStore()

    @Volatile
    private var policy: GeoSharePolicy? = null

    private val listeners = CopyOnWriteArraySet<GeoListener>()

    @Volatile
    var ownPosition: GeoPosition? = null
        private set

    /** Set once the engine has a Context backed policy. */
    fun init(context: Context) {
        if (policy == null) {
            synchronized(this) {
                if (policy == null) {
                    policy = SharedPrefsGeoSharePolicy(context.applicationContext)
                }
            }
        }
    }

    fun policy(): GeoSharePolicy {
        val p = policy
        checkNotNull(p) { "GeoShareEngine.init(context) was not called" }
        return p
    }

    fun store(): FriendLocationStore = store

    fun addListener(listener: GeoListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: GeoListener) {
        listeners.remove(listener)
    }

    // ------------------------------------------------------------------
    // receive path
    // ------------------------------------------------------------------

    /**
     * Entry point for the friend lossless packet callback.
     *
     * Runs on the Tox callback thread, therefore it must be fast and must not
     * throw: a remote peer controls every byte of [data].
     */
    fun onFriendLosslessPacket(friendNumber: Long, data: ByteArray?, length: Int) {
        if (!GeoPacketCodec.looksLikeGeoPacket(data, length)) return
        when (val result = GeoPacketCodec.decode(data, length)) {
            is GeoDecodeResult.Success -> {
                val pubkey = friendPubkey(friendNumber)
                if (pubkey == null) {
                    Log.w(TAG, "geo fix from unknown friend number $friendNumber")
                    return
                }
                val update = store.update(pubkey, result.position)
                store.markPacketReceived(pubkey, System.currentTimeMillis())
                if (update == FriendLocationStore.UpdateResult.ACCEPTED) {
                    notifyFriendFix(pubkey, result.position)
                }
            }

            is GeoDecodeResult.Malformed -> Log.w(TAG, "malformed geo packet: ${result.reason}")
            is GeoDecodeResult.Ignored -> {
                // Not ours - not an error.
            }
        }
    }

    // ------------------------------------------------------------------
    // send path
    // ------------------------------------------------------------------

    /**
     * Sends [position] to every friend the user explicitly shares with.
     *
     * @return number of friends the packet was handed to successfully.
     */
    fun shareOwnPosition(position: GeoPosition): Int {
        ownPosition = position
        notifyOwnFix(position)

        val policy = policy()
        val enabled = policy.enabledFriends()
        if (enabled.isEmpty()) return 0

        val packet = GeoPacketCodec.encode(position)
        var attempted = 0
        var sent = 0
        for (friendNumber in friendNumbers()) {
            val pubkey = friendPubkey(friendNumber) ?: continue
            if (!enabled.contains(pubkey)) continue
            attempted++
            if (sendPacket(friendNumber, packet)) sent++
        }
        if (attempted > 0) {
            // DEBUG level: this fires on every fix (a few times per minute) and
            // is the only place that shows whether the wire packet was actually
            // handed to toxcore (a friend that is offline yields delivered=0).
            Log.d(TAG, "geo fix: ${packet.size}B to $attempted friend(s), delivered=$sent")
        }
        return sent
    }

    /** Sends one fix to one friend, bypassing the policy (used by "send now"). */
    fun sendToFriend(friendNumber: Long, position: GeoPosition): Boolean {
        val packet = GeoPacketCodec.encode(position)
        return sendPacket(friendNumber, packet)
    }

    private fun sendPacket(friendNumber: Long, packet: ByteArray): Boolean {
        return try {
            MainActivity.tox_friend_send_lossless_packet(friendNumber, packet, packet.size) == 1
        } catch (t: Throwable) {
            Log.w(TAG, "could not send geo packet: ${t.javaClass.simpleName}")
            false
        }
    }

    // ------------------------------------------------------------------
    // Tox lookups (all fail soft when Tox is not running yet)
    // ------------------------------------------------------------------

    fun friendNumbers(): LongArray = try {
        MainActivity.tox_self_get_friend_list() ?: LongArray(0)
    } catch (t: Throwable) {
        LongArray(0)
    }

    fun friendPubkey(friendNumber: Long): String? = try {
        HelperFriend.tox_friend_get_public_key__wrapper(friendNumber)?.takeIf { it.length > 10 }
    } catch (t: Throwable) {
        null
    }

    fun friendNumberForPubkey(pubkey: String): Long? = try {
        HelperFriend.tox_friend_by_public_key__wrapper(pubkey).takeIf { it >= 0 }
    } catch (t: Throwable) {
        null
    }

    // ------------------------------------------------------------------
    // listeners
    // ------------------------------------------------------------------

    private fun notifyFriendFix(pubkey: String, position: GeoPosition) {
        for (listener in listeners) {
            try {
                listener.onFriendFix(pubkey, position)
            } catch (t: Throwable) {
                Log.w(TAG, "listener failed: ${t.javaClass.simpleName}")
            }
        }
    }

    private fun notifyOwnFix(position: GeoPosition) {
        for (listener in listeners) {
            try {
                listener.onOwnFix(position)
            } catch (t: Throwable) {
                Log.w(TAG, "listener failed: ${t.javaClass.simpleName}")
            }
        }
    }

    /** Called when the set of friends we share with changes. */
    fun notifySharePolicyChanged() {
        for (listener in listeners) {
            try {
                listener.onSharePolicyChanged()
            } catch (t: Throwable) {
                Log.w(TAG, "listener failed: ${t.javaClass.simpleName}")
            }
        }
    }

    interface GeoListener {
        fun onFriendFix(friendPubkey: String, position: GeoPosition)
        fun onOwnFix(position: GeoPosition)
        fun onSharePolicyChanged()
    }
}
