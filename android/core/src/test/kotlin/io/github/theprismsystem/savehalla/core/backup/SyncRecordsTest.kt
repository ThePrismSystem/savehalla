package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Answer
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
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
            )
        val now = old.upgraded()
        assertEquals(mapOf("org.a:$path" to GameRecord(5, pkg = "org.a")), now.games)
        assertEquals(mapOf("org.a:$path#2" to state), now.conflicts)
        assertEquals(now, now.upgraded())
    }

    @Test
    fun putBacksAlphaTwoNotedOnTheGameMoveToTheirOwnPlace() {
        val old =
            SyncRecords(
                games = mapOf("org.a:$path" to GameRecord(5, pkg = "org.a", pendingPutBack = "/safety/1-a")),
                pendingPutBacks = mapOf("org.b:$path" to "/safety/2-b"),
            )
        val now = old.upgraded()
        assertEquals(mapOf("org.a:$path" to "/safety/1-a", "org.b:$path" to "/safety/2-b"), now.pendingPutBacks)
        assertEquals(GameRecord(5, pkg = "org.a"), now.games["org.a:$path"])
    }

    @Test
    fun recordsFileLoadsThroughTheStoreUnderPackageKeys() {
        val dir = Files.createTempDirectory("records").toFile()
        try {
            val file = File(dir, "records.json")
            val moved = Conflict(path, 5, "org.b")
            val answer = Answer(Choice.KEEP_DEVICE, mapOf("a.srm" to FileEntry("a.srm", false, 1, 2)), 70, "2026-12-23")
            val written =
                SyncRecords(
                    games =
                        mapOf(
                            path to GameRecord(5, pkg = "org.a"),
                            "org.b:$path" to GameRecord(5, pkg = "org.b"),
                            "/sdcard/roms/b.gba" to GameRecord(6),
                        ),
                    conflicts = mapOf(path to Conflict(path, 5, "org.a"), moved.key to moved),
                    answers = mapOf("org.b:$path" to answer),
                    emulatorErrors = mapOf("org.a" to EmulatorError("disk full", 1)),
                )
            file.writeText(Json.encodeToString(SyncRecords.serializer(), written))
            val read =
                JsonFileStore(
                    file,
                    SyncRecords.serializer(),
                    SyncRecords::upgraded,
                ) { SyncRecords() }.read()
            assertEquals(setOf("org.a:$path", "org.b:$path"), read.games.keys)
            assertEquals(setOf("org.a:$path", moved.key), read.conflicts.keys)
            assertEquals(mapOf("org.b:$path" to answer), read.answers)
            assertEquals(EmulatorError("disk full", 1), read.emulatorErrors["org.a"])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun gameMatchedToAnotherRomStartsAFreshRecord() {
        val records =
            SyncRecords()
                .withGame(path, 5, "org.a") { it.copy(contentHash = "a") }
                .withGame(path, 6, "org.a") { it }
        assertEquals(GameRecord(6, pkg = "org.a"), records.game("org.a", path))
    }
}
