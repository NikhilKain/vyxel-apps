package com.vythera.vyxelapps.updater

import org.junit.Assert.*
import org.junit.Test

class InstalledScanPolicyTest {
    @Test fun selectsNewestCompatibleBuildRatherThanFirstIndexEntry() {
        val packages=listOf(FdroidPackage(versionCode=9,minSdkVersion=40),FdroidPackage(versionCode=2),FdroidPackage(versionCode=5,nativecode=listOf("arm64-v8a")))
        assertEquals(5L,compatibleFdroidPackage(packages,33,setOf("arm64-v8a"))!!.versionCode)
    }
    @Test fun incompatibleArchitectureIsNotOffered() {
        assertNull(compatibleFdroidPackage(listOf(FdroidPackage(versionCode=9,nativecode=listOf("x86"))),33,setOf("arm64-v8a")))
    }
    @Test fun differentlySignedStoreBuildIsNotAnUpdate() {
        assertFalse(matchesFdroidSigner("AA11",listOf("BB22")))
        assertTrue(matchesFdroidSigner("AA11",listOf("aa:11")))
    }
}
