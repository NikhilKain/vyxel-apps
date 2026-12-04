package com.vythera.vyxelapps.store

import org.junit.Assert.*
import org.junit.Test

class LocalPasswordsTest {
    @Test fun passwordRoundTripAndWrongPassword() {
        val salt=LocalPasswords.salt()
        val hash=LocalPasswords.hash("Vyxel-test-password",salt)
        assertTrue(LocalPasswords.matches("Vyxel-test-password",salt,hash))
        assertFalse(LocalPasswords.matches("wrong-password",salt,hash))
        assertNotEquals("Vyxel-test-password",hash)
    }
    @Test fun identicalPasswordsHaveDistinctSaltedHashes() {
        val first=LocalPasswords.salt();val second=LocalPasswords.salt()
        assertNotEquals(first,second)
        assertNotEquals(LocalPasswords.hash("password123",first),LocalPasswords.hash("password123",second))
    }
    @Test fun emailIsCaseInsensitive() {assertEquals("person@example.com",LocalPasswords.normalize(" Person@Example.COM "))}
    @Test fun validatesRealInputBoundaries() {
        LocalPasswords.validate("Aanya Kapoor","aanya@example.com","password123")
        listOf(Triple("A","a@b.com","password123"),Triple("Aanya","bad email","password123"),Triple("Aanya","a@b.com","short"))
            .forEach {(name,email,password) -> assertTrue(runCatching {LocalPasswords.validate(name,email,password)}.isFailure)}
    }
}
