package com.beeregg2001.komorebi.data.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ProfilePinHasherTest {

    @Test
    fun hashUsesRandomSaltAndNonPlaintextOutput() {
        val first = ProfilePinHasher.hash("1234")
        val second = ProfilePinHasher.hash("1234")

        assertNotEquals(first.saltBase64, second.saltBase64)
        assertNotEquals(first.hashBase64, second.hashBase64)
        assertFalse(first.hashBase64.contains("1234"))
        assertEquals(ProfilePinHasher.SALT_BYTES, Base64.getDecoder().decode(first.saltBase64).size)
        assertEquals(ProfilePinHasher.KEY_LENGTH_BITS / 8, Base64.getDecoder().decode(first.hashBase64).size)
        assertEquals(4, first.length)
        assertEquals(1, first.version)
    }

    @Test
    fun verifyAcceptsExactMatchAndRejectsWrongOrMalformedInputs() {
        val config = ProfilePinHasher.hash("0429")

        assertTrue(ProfilePinHasher.verify("0429", config))
        assertFalse(ProfilePinHasher.verify("0428", config))
        assertFalse(ProfilePinHasher.verify("429", config))
        assertFalse(ProfilePinHasher.verify("04299", config))
        assertFalse(ProfilePinHasher.verify("042a", config))
        assertFalse(ProfilePinHasher.verify("0429", null))
        assertFalse(ProfilePinHasher.verify("0429", config.copy(version = 99)))
        assertFalse(ProfilePinHasher.verify("0429", config.copy(saltBase64 = "not-valid-base64!!!")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun hashRejectsShortPin() {
        ProfilePinHasher.hash("123")
    }

    @Test(expected = IllegalArgumentException::class)
    fun hashRejectsNonDigitPin() {
        ProfilePinHasher.hash("12a4")
    }
}
