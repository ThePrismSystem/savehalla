package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class CollectTypesTest {
    private val game = GameIdentity("gamecube", "47534845", "GSHE", "GSHE", 0)

    private fun request(state: ByteArray?) =
        CollectRequest(game, "dolphin_standalone", "/g/x.iso", "/s", emptyList(), emptyMap(), null, state)

    private fun collected(state: ByteArray) = CollectResult.Collected("a.gci", "c", SaveChange.CHANGED, state)

    @Test
    fun requestsCompareStateByContent() {
        assertEquals(request(byteArrayOf(1, 2)), request(byteArrayOf(1, 2)))
        assertEquals(request(byteArrayOf(1, 2)).hashCode(), request(byteArrayOf(1, 2)).hashCode())
        assertEquals(request(null), request(null))
        assertEquals(request(null).hashCode(), request(null).hashCode())
        assertNotEquals(request(byteArrayOf(1)), request(byteArrayOf(2)))
        assertNotEquals(request(null), request(byteArrayOf(1)))
        assertNotEquals(request(byteArrayOf(1)), request(null))
        assertNotEquals<Any>(request(null), "not a request")
    }

    @Test
    fun collectedComparesStateByContent() {
        assertEquals(collected(byteArrayOf(4)), collected(byteArrayOf(4)))
        assertEquals(collected(byteArrayOf(4)).hashCode(), collected(byteArrayOf(4)).hashCode())
        assertNotEquals(collected(byteArrayOf(4)), collected(byteArrayOf(5)))
        assertNotEquals<Any>(collected(byteArrayOf(4)), CollectResult.NoSaves())
    }

    @Test
    fun noSavesComparesStateByContent() {
        val none = CollectResult.NoSaves(listOf("SONIC"), byteArrayOf(4))
        assertEquals(none, CollectResult.NoSaves(listOf("SONIC"), byteArrayOf(4)))
        assertEquals(none.hashCode(), CollectResult.NoSaves(listOf("SONIC"), byteArrayOf(4)).hashCode())
        assertNotEquals(none, CollectResult.NoSaves(listOf("SONIC"), byteArrayOf(5)))
        assertNotEquals(none, CollectResult.NoSaves(state = byteArrayOf(4)))
        assertNotEquals<Any>(none, collected(byteArrayOf(4)))
    }

    @Test
    fun requestsOfOtherDiscsOrFoldersDiffer() {
        assertNotEquals(request(null), request(null).copy(discIds = listOf("SCUS-94163")))
        assertNotEquals(request(null), request(null).copy(redirects = mapOf("saves" to "/sd")))
    }
}
