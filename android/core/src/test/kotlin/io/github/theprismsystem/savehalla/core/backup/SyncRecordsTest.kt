package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.GameIdentity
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
        assertEquals(mapOf(path to "a"), records.forPackage("org.a").mapValues { it.value.contentHash })
        assertEquals(setOf(path, "/sdcard/roms/c.gba"), records.forPackage("org.b").keys)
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
        val save = Conflict(path, 5, "org.a")
        val state = Conflict(path, 5, "org.a", slot = 2)
        val old =
            SyncRecords(
                games =
                    mapOf(
                        GameKey("", path) to GameRecord(5, pkg = "org.a"),
                        GameKey("", "/sdcard/roms/b.gba") to GameRecord(6),
                    ),
                conflicts = mapOf(ConflictKey.parse(path) to save, ConflictKey.parse("$path#2") to state),
                noCore = setOf(GameKey("", path)),
            )
        val now = old.upgraded()
        assertEquals(mapOf(GameKey("org.a", path) to GameRecord(5, pkg = "org.a")), now.games)
        // The next sync finds a state's conflict again, by the state's file.
        assertEquals(mapOf(save.key to save), now.conflicts)
        assertEquals(emptySet(), now.noCore)
        assertEquals(now, now.upgraded())
    }

    @Test
    fun putBacksAlphaTwoNotedOnTheGameMoveToTheirOwnPlace() {
        val old =
            SyncRecords(
                games = mapOf(GameKey("org.a", path) to GameRecord(5, pkg = "org.a", pendingPutBack = "/safety/1-a")),
                pendingPutBacks = mapOf(GameKey("org.b", path) to "/safety/2-b"),
            )
        val now = old.upgraded()
        assertEquals(
            mapOf(GameKey("org.a", path) to "/safety/1-a", GameKey("org.b", path) to "/safety/2-b"),
            now.pendingPutBacks,
        )
        assertEquals(GameRecord(5, pkg = "org.a"), now.games[GameKey("org.a", path)])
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
                            GameKey("", path) to GameRecord(5, pkg = "org.a"),
                            GameKey("org.b", path) to GameRecord(5, pkg = "org.b"),
                            GameKey("", "/sdcard/roms/b.gba") to GameRecord(6),
                        ),
                    conflicts = mapOf(ConflictKey.parse(path) to Conflict(path, 5, "org.a"), moved.key to moved),
                    answers = mapOf(ConflictKey(GameKey("org.b", path)) to answer),
                    emulatorErrors = mapOf("org.a" to EmulatorError("disk full", 1)),
                )
            file.writeText(Json.encodeToString(SyncRecords.serializer(), written))
            val read =
                JsonFileStore(
                    file,
                    SyncRecords.serializer(),
                    SyncRecords::upgraded,
                ) { SyncRecords() }.read()
            assertEquals(setOf(GameKey("org.a", path), GameKey("org.b", path)), read.games.keys)
            assertEquals(setOf(ConflictKey(GameKey("org.a", path)), moved.key), read.conflicts.keys)
            assertEquals(mapOf(ConflictKey(GameKey("org.b", path)) to answer), read.answers)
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

    private val zelda = GameIdentity("switch", "0100", "0100", "0100", 0)

    @Test
    fun eachPackageHasItsOwnSigilState() {
        val records =
            SyncRecords().withSigilState("org.a", zelda, "eden", byteArrayOf(1)).withSigilState(
                "org.b",
                zelda,
                "eden",
                byteArrayOf(2),
            )
        assertEquals(listOf<Byte>(1), records.sigilStateFor("org.a", zelda, "eden")?.toList())
        assertEquals(listOf<Byte>(2), records.sigilStateFor("org.b", zelda, "eden")?.toList())
    }

    @Test
    fun stateAlphaTwoSharedCountsForPackagesThatSyncedUntilTheyHaveTheirOwn() {
        val shared = SyncRecords(sigilState = mapOf(SigilStateKey.parse("switch/eden") to "AQ=="))
        assertEquals(null, shared.sigilStateFor("org.a", zelda, "eden"))
        val synced = shared.withGame(path, 5, "org.a") { it }.withGame(path, 5, "org.b") { it }
        val own = synced.withSigilState("org.a", zelda, "eden", byteArrayOf(2))
        assertEquals(listOf<Byte>(2), own.sigilStateFor("org.a", zelda, "eden")?.toList())
        assertEquals(listOf<Byte>(1), own.sigilStateFor("org.b", zelda, "eden")?.toList())
    }

    /** SaveHalla's own state for hakuX is one game's hash, so one game's can't stand for another's. */
    @Test
    fun hakuxGamesDontShareAState() {
        val halo = GameIdentity("xbox", "4D530004", "4D530004", "MS-004", 0)
        val fable = halo.copy(titleId = "4D530064", saveId = "4D530064")
        val records =
            SyncRecords(sigilState = mapOf(SigilStateKey.parse("xbox/hakux") to "AQ=="))
                .withGame(path, 5, "org.a") { it }
                .withSigilState("org.a", halo, "hakux", byteArrayOf(3))
        assertEquals(listOf<Byte>(3), records.sigilStateFor("org.a", halo, "hakux")?.toList())
        assertEquals(null, records.sigilStateFor("org.a", fable, "hakux"))
        // After alpha.2 a game can have a record and no state, and its record tells what was synced.
        val synced = GameRecord(1, contentHash = "synced")
        assertEquals(true, records.lostState("org.a", fable, "hakux", synced))
        assertEquals(false, records.lostState("org.a", fable, "hakux", GameRecord(1)))
        assertEquals(false, records.lostState("org.a", fable, "hakux", null))
        assertEquals(false, records.lostState("org.a", halo, "hakux", synced))
        assertEquals(false, records.lostState("org.a", fable, "eden", synced))
    }

    @Test
    fun aGameLacksACoreOnlyWhenNoOtherRetroArchHasSyncedIt() {
        val records =
            SyncRecords(noCore = setOf(GameKey("org.ra", path), GameKey("org.ra", "/g/other.gba")))
                .withGame(path, 5, "org.ra64") { it }
                .withGame("/g/other.gba", 6, "org.ra") { it }
        val packages = records.packagesByGame(setOf("org.ra", "org.ra64"))
        assertEquals(mapOf(path to listOf("org.ra64"), "/g/other.gba" to listOf("org.ra")), packages)
    }

    @Test
    fun stateSlotsCountTheOnesAlphaTwoKept() {
        val record =
            GameRecord(5, states = mapOf("a.s03" to StateRecord(3, "x"), "b.s03" to StateRecord(3, "y")))
                .copy(stateHashes = mapOf(1 to "z"))
        assertEquals(listOf(1, 3), record.stateSlots())
        assertEquals(emptyList(), GameRecord(5).stateSlots())
    }

    @Test
    fun aGameIsLeftOutOnlyInWatchedPackagesAndWhenNoOtherSyncsIt() {
        val synced = SyncRecords().withGame(path, 5, "org.b") { it }
        val records =
            synced.copy(
                leftOut =
                    mapOf(
                        GameKey("org.a", path) to LeftOut.NO_ID,
                        GameKey("org.a", "/g/other.gba") to LeftOut.NO_CORE_INFO,
                        GameKey("org.gone", "/g/third.gba") to LeftOut.NO_ID,
                    ),
            )
        assertEquals(mapOf("/g/other.gba" to LeftOut.NO_CORE_INFO), records.leftOutOf(setOf("org.a", "org.b")))
        val noCore =
            records.copy(
                noCore =
                    setOf(
                        GameKey("org.a", path),
                        GameKey("org.a", "/g/other.gba"),
                        GameKey("org.a", "/g/fourth.gba"),
                        GameKey("org.gone", "/g/fifth.gba"),
                    ),
            )
        assertEquals(2, noCore.leftOutCount(setOf("org.a", "org.b")))
    }

    @Test
    fun aSharedVolumesErrorFromAlphaThreeIsLookedAtAgain() {
        val volume = "saves/Genesis Plus GX/scd_U.brm"
        val own = "saves/mGBA/Quest.srm"
        val failed = { file: String ->
            GameRecord(
                5,
                snapshot = mapOf(file to FileEntry(file, false, 1, 1)),
                errors = GameErrors(save = "${NOT_COLLECTED}x"),
            )
        }
        val now =
            SyncRecords(
                mapOf(
                    GameKey("org.a", "/cd") to failed(volume),
                    GameKey("org.a", "/gba") to failed(own),
                    GameKey("org.a", "/none") to failed(own).copy(snapshot = emptyMap()),
                ),
            ).upgraded().games
        assertEquals("${NOT_COLLECTED}x", now[GameKey("org.a", "/none")]?.problem)
        assertEquals(GameRecord(5), now[GameKey("org.a", "/cd")])
        assertEquals(failed(own), now[GameKey("org.a", "/gba")])
    }

    @Test
    fun alphaTwosErrorBecomesTheSaves() {
        val key = GameKey("org.a", path)
        val old =
            SyncRecords(mapOf(key to GameRecord(5, lastError = "DAMAGED"), GameKey("org.a", "/b") to GameRecord(6)))
        val now = old.upgraded().games
        assertEquals(GameRecord(5, errors = GameErrors(save = "DAMAGED")), now[key])
        assertEquals(GameRecord(6), now[GameKey("org.a", "/b")])
    }

    @Test
    fun rommsCopyIsAsOldAsTheLastUploadOrDownload() {
        assertEquals(null, GameRecord(5).inRommAtMs)
        assertEquals(7, GameRecord(5, pulledAtMs = 7).inRommAtMs)
        assertEquals(9, GameRecord(5, uploadedAtMs = 9, pulledAtMs = 7).inRommAtMs)
    }

    @Test
    fun theRommIdAlphaOneKeptAsAHashMovesToItsOwnPlace() {
        val key = GameKey("org.a", path)
        val old = SyncRecords(games = mapOf(key to GameRecord(5, contentHash = "\u0000RomM save 70", pkg = "org.a")))
        val now = old.upgraded()
        assertEquals(SyncedBase.RommId(70), now.games.getValue(key).base)
        assertEquals(now, now.upgraded())
        val hashed = SyncRecords(games = mapOf(key to GameRecord(5, contentHash = "abc", pkg = "org.a")))
        assertEquals(
            SyncedBase.Hash("abc"),
            hashed
                .upgraded()
                .games
                .getValue(key)
                .base,
        )
        assertEquals(null, GameRecord(5).base)
    }
}
