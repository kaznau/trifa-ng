package com.zoffcc.applications.trifa.geoloc

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap

/**
 * Per friend opt-in for location sharing.
 *
 * Sharing is off by default for every friend: location is the most sensitive
 * data this app handles, so it must never be on implicitly. The legacy
 * implementation kept this in a static `HashMap` inside MainActivity, so the
 * consent survived neither process death nor a crash, and it was writable from
 * any class holding the (public static) map.
 */
interface GeoSharePolicy {

    fun isSharingEnabled(friendPubkey: String): Boolean

    fun setSharingEnabled(friendPubkey: String, enabled: Boolean)

    /** Snapshot of all friends the user currently shares the position with. */
    fun enabledFriends(): Set<String>

    /** Revokes sharing for every friend at once ("stop sharing my location"). */
    fun disableAll()
}

/** Test double / in process default, used by unit tests. */
class InMemoryGeoSharePolicy(initiallyEnabled: Set<String> = emptySet()) : GeoSharePolicy {

    private val enabled = ConcurrentHashMap<String, Boolean>()

    init {
        initiallyEnabled.filter { it.isNotEmpty() }.forEach { enabled[it] = true }
    }

    override fun isSharingEnabled(friendPubkey: String): Boolean = enabled[friendPubkey] == true

    override fun setSharingEnabled(friendPubkey: String, enabled: Boolean) {
        if (friendPubkey.isEmpty()) return
        if (enabled) this.enabled[friendPubkey] = true else this.enabled.remove(friendPubkey)
    }

    override fun enabledFriends(): Set<String> = HashSet(enabled.keys)

    override fun disableAll() = enabled.clear()
}

/** Persistent implementation. Values are stored as a set of public keys. */
class SharedPrefsGeoSharePolicy(
    context: Context,
    preferencesName: String = PREFS_NAME,
) : GeoSharePolicy {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    override fun isSharingEnabled(friendPubkey: String): Boolean =
        prefs.getStringSet(KEY_ENABLED, emptySet())?.contains(friendPubkey) == true

    override fun setSharingEnabled(friendPubkey: String, enabled: Boolean) {
        if (friendPubkey.isEmpty()) return
        val current = HashSet(prefs.getStringSet(KEY_ENABLED, emptySet()) ?: emptySet())
        val changed = if (enabled) current.add(friendPubkey) else current.remove(friendPubkey)
        if (changed) {
            // SharedPreferences keeps the returned set by reference on some
            // Android versions; always write a defensive copy.
            prefs.edit().putStringSet(KEY_ENABLED, HashSet(current)).apply()
        }
    }

    override fun enabledFriends(): Set<String> =
        HashSet(prefs.getStringSet(KEY_ENABLED, emptySet()) ?: emptySet())

    override fun disableAll() {
        prefs.edit().remove(KEY_ENABLED).apply()
    }

    companion object {
        const val PREFS_NAME = "trifa_geo_share"
        private const val KEY_ENABLED = "enabled_friend_pubkeys"
    }
}
