package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import kotlin.test.Test
import kotlin.test.assertEquals

class SyncRecordsTest {
    private val path = "/sdcard/roms/a.gba"

    @Test
    fun twoPackagesKeepTheirOwnRecordOfAGame() {
        val records =
            SyncRecords()
                .withGame(path, 5, "org.a") { it.copy(contentHash = "a") }
                .withGame(path, 5, "org.b") { it.copy(contentHash = "b") }
        assertEquals("a", records.game("org.a", path)?.contentHash)
        assertEquals("b", records.game("org.b", path)?.contentHash)
    }

    @Test
    fun forPackageListsOnlyThatPackagesGamesByPath() {
        val records =
            SyncRecords()
                .withGame(path, 5, "org.a") { it.copy(contentHash = "a") }
                .withGame(path, 5, "org.b") { it.copy(contentHash = "b") }
                .withGame("/sdcard/roms/c.gba", 6, "org.b") { it }
        assertEquals(mapOf(path to "a"), records.forPackage("org.a").games.mapValues { it.value.contentHash })
        assertEquals(setOf(path, "/sdcard/roms/c.gba"), records.forPackage("org.b").games.keys)
    }

    @Test
    fun sameFailureNotifiesOnce() {
        val (once, first) = SyncRecords().withEmulatorError("org.a", EmulatorError("disk full", 1))
        val (twice, second) = once.withEmulatorError("org.a", EmulatorError("disk full", 2))
        val (other, third) = twice.withEmulatorError("org.a", EmulatorError("no space left", 3))
        assertEquals(listOf(true, false, true), listOf(first, second, third))
        assertEquals(EmulatorError("disk full", 2), twice.emulatorErrors["org.a"])
        assertEquals(EmulatorError("no space left", 3), other.emulatorErrors["org.a"])
    }

    @Test
    fun alphaOneRecordsMoveToPackageKeys() {
        val state = Conflict(path, 5, "org.a", slot = 2)
        val old =
            SyncRecords(
                games = mapOf(path to GameRecord(5, pkg = "org.a"), "/sdcard/roms/b.gba" to GameRecord(6)),
                conflicts = mapOf("$path#2" to state),
                answers =
                    mapOf(
                        path to Choice.KEEP_ROMM,
                        "$path#2" to Choice.KEEP_DEVICE,
                        "/sdcard/roms/gone.gba" to Choice.KEEP_ROMM,
                    ),
            )
        val now = old.keyedByPackage()
        assertEquals(mapOf("org.a:$path" to GameRecord(5, pkg = "org.a")), now.games)
        assertEquals(mapOf("org.a:$path#2" to state), now.conflicts)
        assertEquals(mapOf("org.a:$path" to Choice.KEEP_ROMM, "org.a:$path#2" to Choice.KEEP_DEVICE), now.answers)
        assertEquals(now, now.keyedByPackage())
    }
}
