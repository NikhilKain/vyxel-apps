package com.vythera.vyxelapps.store

import org.junit.Assert.assertEquals
import org.junit.Test

class PageTrailTest {
    @Test fun profileChildReturnsToProfile() {
        val profile=PageTrail().open("Account")
        assertEquals(profile,profile.open("Favourites").back())
        assertEquals(PageTrail(),profile.back())
    }
    @Test fun finishingAddRepositoryReturnsToItsExistingListWithoutALoop() {
        val list=PageTrail().open("Account").open("Custom repos")
        val added=list.open("Add repository").open("Custom repos")
        assertEquals(list,added)
        assertEquals("Account",added.back().current)
    }
    @Test fun repeatedNavigationAndLegacyTrackingHaveStableParents() {
        val list=PageTrail().open("Updates and installed")
        assertEquals(list,list.open("Updates and installed"))
        assertEquals(list,list.open("Track an installed app").back())
        assertEquals("Updates and installed",PageTrail("Track an installed app").back().current)
    }
}
