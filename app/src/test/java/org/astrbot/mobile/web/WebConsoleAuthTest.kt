package org.astrbot.mobile.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebConsoleAuthTest {
    @Test
    fun tokensAreRandomHexSecrets() {
        val first = WebConsoleAuth.generate()
        val second = WebConsoleAuth.generate()
        assertEquals(32, first.length)
        assertTrue(first.all { it in "0123456789abcdef" })
        assertNotEquals(first, second)
    }

    @Test
    fun onlyTheMintedTokenUnlocksTheApi() {
        val token = WebConsoleAuth.generate()
        assertTrue(WebConsoleAuth.matches(token, token))
        assertFalse(WebConsoleAuth.matches(token, null))
        assertFalse(WebConsoleAuth.matches(token, ""))
        assertFalse(WebConsoleAuth.matches(token, token.dropLast(1)))
        assertFalse(WebConsoleAuth.matches(token, token + "0"))
        assertFalse(WebConsoleAuth.matches("", token))
    }
}
