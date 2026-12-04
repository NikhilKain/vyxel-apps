package com.vythera.vyxelapps.store

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LocalAccountTest {
    @Test fun registerRestartLogoutAndAccountIsolation() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val repo=DeviceAccountRepository(context)
        val suffix=java.util.UUID.randomUUID().toString()
        val a="first-$suffix@example.com";val b="second-$suffix@example.com"
        val created=repo.register("First Person",a,"test-password-123")
        assertEquals(a,DeviceAccountRepository(context).restore()?.email)
        repo.save(created.copy(theme="atelier",onboarded=true))
        repo.signOut()
        assertNull(DeviceAccountRepository(context).restore())
        assertTrue(runCatching {repo.signIn(a,"wrong")}.isFailure)
        assertTrue(runCatching {repo.register("Duplicate",a.uppercase(),"test-password-123")}.isFailure)
        repo.register("Second Person",b,"another-password")
        assertEquals("material",repo.restore()?.theme)
        repo.signOut()
        assertEquals("atelier",repo.signIn(a.uppercase(),"test-password-123").theme)
        repo.signOut()
    }
}
