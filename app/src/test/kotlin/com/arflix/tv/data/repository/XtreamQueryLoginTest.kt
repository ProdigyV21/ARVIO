package com.arflix.tv.data.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XtreamQueryLoginTest {
    @Test
    fun getPhpLoginIsRecognised() {
        assertTrue(xtreamQueryLoginPresent(setOf("username", "password", "type", "output")))
        assertTrue(xtreamQueryLoginPresent(setOf("user", "pass")))
        assertTrue(xtreamQueryLoginPresent(setOf("Username", "Password")))
    }

    @Test
    fun addressWithoutFullLoginIsNot() {
        assertFalse(xtreamQueryLoginPresent(emptySet()))
        assertFalse(xtreamQueryLoginPresent(setOf("username")))
        assertFalse(xtreamQueryLoginPresent(setOf("token", "type")))
    }
}
