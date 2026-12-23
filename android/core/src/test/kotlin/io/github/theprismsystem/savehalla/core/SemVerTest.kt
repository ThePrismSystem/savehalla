package io.github.theprismsystem.savehalla.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SemVerTest {
    @Test
    fun parsesRommVersion() {
        assertEquals(SemVer(5, 5, 2), SemVer.parse("5.5.2"))
    }

    @Test
    fun ignoresSuffix() {
        assertEquals(SemVer(5, 6, 0), SemVer.parse("5.6.0-beta.1"))
    }

    @Test
    fun rejectsGarbage() {
        assertNull(SemVer.parse("dev"))
    }

    @Test
    fun orders() {
        assertTrue(SemVer(5, 5, 0) < SemVer(5, 10, 0))
        assertTrue(SemVer(5, 5, 2) > SemVer(5, 5, 1))
        assertTrue(SemVer(6, 0, 0) > SemVer(5, 99, 99))
    }
}
