package com.zoffcc.applications.trifa.geoloc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoSharePolicyTest {

    @Test
    fun nothingIsSharedByDefault() {
        val policy = InMemoryGeoSharePolicy()
        assertFalse(policy.isSharingEnabled("A"))
        assertTrue(policy.enabledFriends().isEmpty())
    }

    @Test
    fun enablingAndDisablingOneFriendDoesNotAffectOthers() {
        val policy = InMemoryGeoSharePolicy()
        policy.setSharingEnabled("A", true)
        policy.setSharingEnabled("B", true)
        policy.setSharingEnabled("A", false)
        assertFalse(policy.isSharingEnabled("A"))
        assertTrue(policy.isSharingEnabled("B"))
        assertEquals(setOf("B"), policy.enabledFriends())
    }

    @Test
    fun enabledFriendsIsASnapshot() {
        val policy = InMemoryGeoSharePolicy(setOf("A"))
        val snapshot = policy.enabledFriends()
        policy.setSharingEnabled("B", true)
        assertEquals(setOf("A"), snapshot)
        assertEquals(setOf("A", "B"), policy.enabledFriends())
    }

    @Test
    fun disableAllRevokesEverything() {
        val policy = InMemoryGeoSharePolicy(setOf("A", "B", "C"))
        policy.disableAll()
        assertTrue(policy.enabledFriends().isEmpty())
    }

    @Test
    fun emptyKeyIsIgnored() {
        val policy = InMemoryGeoSharePolicy()
        policy.setSharingEnabled("", true)
        assertTrue(policy.enabledFriends().isEmpty())
    }

    @Test
    fun initialPolicyHonoursGivenConsent() {
        val policy = InMemoryGeoSharePolicy(initiallyEnabled = setOf("A", ""))
        assertTrue(policy.isSharingEnabled("A"))
        assertEquals(1, policy.enabledFriends().size)
    }
}
