package com.vythera.vyxelapps

import com.vythera.vyxelapps.expressive.data.model.*
import org.junit.Assert.*
import org.junit.Test

class DeviceOnlyTest {
    private val item = AppItem(id = "installed:example.app", source = SourceId.GitHub, name = "Example")
    @Test fun missingSourceIsNotAGithubRepository() { assertTrue(item.isDeviceOnly) }
    @Test fun resolvedSourceKeepsItsReleaseLookup() {
        assertFalse(item.copy(sourceCodeUrl = "https://github.com/owner/repo").isDeviceOnly)
        assertFalse(item.copy(downloadUrl = "https://example.org/app.apk").isDeviceOnly)
        assertFalse(item.copy(id = "GitHub:owner/repo").isDeviceOnly)
    }
}