package io.github.theprismsystem.savehalla.core.signin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignInScopesTest {
    @Test
    fun syncAsksOnlyForWhatItReadsAndWrites() {
        assertEquals(
            listOf(
                "me.read",
                "roms.read",
                "platforms.read",
                "assets.read",
                "assets.write",
                "devices.read",
                "devices.write",
            ),
            SignInScopes.of(uploadGames = false),
        )
    }

    @Test
    fun uploadingGamesAsksForWriteAndScan() {
        val scopes = SignInScopes.of(uploadGames = true)
        assertTrue(scopes.containsAll(SignInScopes.of(uploadGames = false)))
        assertEquals(listOf("roms.write", "tasks.run"), scopes - SignInScopes.of(uploadGames = false).toSet())
    }

    @Test
    fun uploadsNeedWriteButNotScan() {
        assertTrue(SignInScopes.allowUploads(setOf("roms.read", "roms.write")))
        assertFalse(SignInScopes.allowUploads(setOf("roms.read", "tasks.run")))
    }
}
