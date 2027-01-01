package org.astrbot.mobile.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class ConsoleCredentialsTest {
    @Test
    fun bootstrapPairIsDocumentedAsInitialCredentials() {
        assertEquals("123456", ConsoleAccountRules.DEFAULT_USERNAME)
        assertEquals("123456", ConsoleAccountRules.DEFAULT_PASSWORD)
    }

    @Test
    fun firstRotationRequiresAUsernameOtherThanTheBootstrapValue() {
        assertNotNull(ConsoleAccountRules.validateNewUsername("123456", "123456"))
        assertNotNull(ConsoleAccountRules.validateNewUsername("ab", "123456"))
        assertNull(ConsoleAccountRules.validateNewUsername("operator", "123456"))
        // Once rotated, changing the password again may keep the chosen account name.
        assertNull(ConsoleAccountRules.validateNewUsername("operator", "operator"))
    }

    @Test
    fun replacementPasswordMustBeStrongAndNotTheBootstrapValue() {
        assertNotNull(ConsoleAccountRules.validateNewPassword("123456"))
        assertNotNull(ConsoleAccountRules.validateNewPassword("Short1A"))
        assertNotNull(ConsoleAccountRules.validateNewPassword("alllowercase1"))
        assertNotNull(ConsoleAccountRules.validateNewPassword("NoDigitsHere"))
        assertNotNull(ConsoleAccountRules.validateNewPassword("Has Space 123"))
        assertNull(ConsoleAccountRules.validateNewPassword("StrongPass123"))
    }

    @Test
    fun pbkdf2HashIsSaltedAndVerifiable() {
        val salt = ByteArray(ConsoleAccountRules.SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val hash = ConsolePasswordHasher.hash(
            "StrongPass123",
            salt,
            ConsoleAccountRules.HASH_ITERATIONS,
        )
        assertTrue(hash.isNotBlank())
        assertTrue(
            ConsolePasswordHasher.verify(
                "StrongPass123",
                salt,
                ConsoleAccountRules.HASH_ITERATIONS,
                hash,
            ),
        )
        assertTrue(
            !ConsolePasswordHasher.verify(
                "OtherPass456",
                salt,
                ConsoleAccountRules.HASH_ITERATIONS,
                hash,
            ),
        )
        assertEquals(
            hash,
            ConsolePasswordHasher.hash(
                "StrongPass123",
                salt,
                ConsoleAccountRules.HASH_ITERATIONS,
            ),
        )
    }
}
