package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val PSP = "org.psp"

class ShareTargetsTest {
    private fun definition(
        pkg: String,
        layout: String,
        platform: String = "psx",
        perCore: Boolean = false,
    ) = EmulatorDefinition(
        pkg,
        pkg,
        listOf(pkg),
        layout,
        listOf(platform),
        mapOf(platform to listOf("chd")),
        emptyList(),
        perCore = perCore,
    )

    private val definitions =
        listOf(
            definition(DUCK, "duckstation"),
            definition(ARMS, "armsx1"),
            definition(RETRO, "retroarch", perCore = true),
            definition(PSP, "ppsspp_standalone", "psp"),
        )
    private val settings =
        Settings(
            serverUrl = "https://romm.example",
            deviceId = "dev-1",
            backupStarted = true,
            watched = setOf(DUCK, ARMS, RETRO, PSP),
        )
    private val game = LocalGame(FF7, 1, 1, "psx", null, null, savedIn = setOf(DUCK, ARMS))

    private fun offered(
        game: LocalGame = this.game,
        records: SyncRecords = SyncRecords(),
        settings: Settings = this.settings,
        shares: ShareRecords = ShareRecords(),
        from: String = DUCK,
    ) = ShareTargets(settings, records, shares, definitions).of(game, from).associate { it.pkg to it.has }

    private fun played(
        pkg: String,
        layout: String,
    ) = SyncRecords(mapOf(GameKey(pkg, FF7) to GameRecord(1, layout = layout)))

    @Test
    fun theOthersOfTheConsoleAreOffered() {
        assertEquals(mapOf(ARMS to ShareTarget.Has.OWN_SAVE, RETRO to ShareTarget.Has.NO_SAVE), offered())
    }

    @Test
    fun aCoreOfAnotherFormatIsNotOffered() {
        assertEquals(setOf(ARMS, RETRO), offered(records = played(RETRO, "swanstation")).keys)
        assertEquals(setOf(ARMS), offered(records = played(RETRO, "a core of its own")).keys)
    }

    @Test
    fun nothingIsOfferedWithoutASaveOrAKnownFormat() {
        assertEquals(emptyMap(), offered(from = RETRO))
        assertEquals(emptyMap(), offered(game.copy(onlyInRomm = setOf(DUCK))))
        assertEquals(emptyMap(), offered(game.copy(platform = null)))
    }

    @Test
    fun onlyEmulatorsThatAreOnAndReadableAreOffered() {
        assertEquals(setOf(RETRO), offered(settings = settings.copy(watched = setOf(DUCK, RETRO))).keys)
        assertEquals(emptyMap(), offered(settings = settings.copy(backupStarted = false)))
        val leftOut = SyncRecords(leftOut = mapOf(GameKey(ARMS, FF7) to LeftOut.NO_ID))
        assertEquals(setOf(RETRO), offered(records = leftOut).keys)
    }

    @Test
    fun oneThatSavesInTheSameFolderIsNotOffered() {
        val roots = SyncRecords(saveRoots = mapOf(DUCK to "/saves", ARMS to "/saves"))
        assertEquals(setOf(RETRO), offered(records = roots).keys)
    }

    @Test
    fun whatEachHasIsTold() {
        assertEquals(ShareTarget.Has.NO_SAVE, offered(game.copy(onlyInRomm = setOf(ARMS)))[ARMS])
        val none = SyncRecords(withoutSave = mapOf(GameKey(ARMS, FF7) to ""))
        assertEquals(ShareTarget.Has.NO_SAVE, offered(records = none)[ARMS])
        val behind = Member("old", emptyMap(), 1)
        val save = SharedSave("new", 2, mapOf(DUCK to Member("new", emptyMap(), 2), ARMS to behind))
        assertEquals(ShareTarget.Has.OWN_SAVE, offered(shares = ShareRecords(mapOf(FF7 to save)))[ARMS])
        val same = save.copy(members = save.members + (ARMS to Member("new", emptyMap(), 2)))
        assertEquals(ShareTarget.Has.SAME_SAVE, offered(shares = ShareRecords(mapOf(FF7 to same)))[ARMS])
        val without =
            save.copy(
                members =
                    mapOf(
                        ARMS to Member("new", emptyMap(), 2),
                        RETRO to Member("new", emptyMap(), 2),
                    ),
            )
        assertEquals(ShareTarget.Has.OWN_SAVE, offered(shares = ShareRecords(mapOf(FF7 to without)))[ARMS])
        val asked = ShareRecords(mapOf(FF7 to same), mapOf(FF7 to ShareQuestion(emptyMap())))
        assertEquals(ShareTarget.Has.OWN_SAVE, offered(shares = asked)[ARMS])
    }

    @Test
    fun theTimeOfASaveIsThatOfItsFiles() {
        val files = mapOf("a" to FileEntry("a", false, 1, 5), "b" to FileEntry("b", false, 1, 9))
        val records = SyncRecords(mapOf(GameKey(DUCK, FF7) to GameRecord(1, files)))
        val targets = ShareTargets(settings, records, ShareRecords(), definitions)
        assertEquals(9, targets.changedAtMs(FF7, DUCK))
        assertNull(targets.changedAtMs(FF7, ARMS))
    }

    @Test
    fun partnersCanUseTheSavesOfEachOther() {
        val retro = definition(RETRO, "retroarch", perCore = true).copy(platforms = listOf("psx", "genesis"))
        val md = listOf("org.md", "org.md2").map { definition(it, "libretro", "genesis") }
        val all = definitions.filter { it.id != RETRO } + retro + md
        val watching = settings.copy(watched = settings.watched + "org.md" + "org.md2")
        val targets = ShareTargets(watching, SyncRecords(), ShareRecords(), all)
        assertEquals(listOf(ARMS, RETRO), targets.partners(DUCK).sorted())
        assertEquals(listOf(ARMS, DUCK), targets.partners(RETRO).sorted())
        assertEquals(listOf("org.md2"), targets.partners("org.md"))
        assertEquals(emptyList(), targets.partners(PSP))
        assertEquals(emptyList(), targets.partners("org.unknown"))
    }

    @Test
    fun theEmulatorsThatHaveTheGameAreKnown() {
        val records =
            SyncRecords(
                mapOf(
                    GameKey(ARMS, FF7) to GameRecord(1),
                    GameKey("org.off", FF7) to GameRecord(1),
                    GameKey(RETRO, "/x") to GameRecord(2),
                ),
            )
        val targets = ShareTargets(settings, records, ShareRecords(), definitions)
        assertEquals(setOf(ARMS, DUCK), targets.playing(FF7, DUCK))
    }

    @Test
    fun anEmulatorThatIsNotKnownIsNotOffered() {
        val watching = settings.copy(watched = settings.watched + "org.unknown")
        assertEquals(setOf(ARMS, RETRO), offered(settings = watching).keys)
        val targets = ShareTargets(watching, SyncRecords(), ShareRecords(), definitions)
        assertEquals(listOf(ARMS, RETRO), targets.partners(DUCK).sorted())
        val seen = SyncRecords(mapOf(GameKey(DUCK, FF7) to GameRecord(1)))
        assertNull(ShareTargets(settings, seen, ShareRecords(), definitions).changedAtMs(FF7, DUCK))
    }

    @Test
    fun aCopiedSaveIsKnownByItsHash() {
        fun has(
            there: GameRecord,
            here: GameRecord = GameRecord(1, contentHash = "a", layout = "duckstation"),
        ) = offered(records = SyncRecords(mapOf(GameKey(DUCK, FF7) to here, GameKey(ARMS, FF7) to there)))[ARMS]

        val copy = GameRecord(1, contentHash = "a", layout = "armsx1")
        assertEquals(ShareTarget.Has.SAME_SAVE, has(copy))
        assertEquals(ShareTarget.Has.OWN_SAVE, has(copy.copy(contentHash = "b")))
        // These saves are still to be uploaded, so the records tell of RomM's.
        assertEquals(ShareTarget.Has.OWN_SAVE, has(copy.copy(putBackHere = true)))
        assertEquals(ShareTarget.Has.OWN_SAVE, has(copy, copy.copy(layout = "duckstation", putBackHere = true)))
        assertEquals(ShareTarget.Has.OWN_SAVE, has(GameRecord(1), GameRecord(1)))
    }
}
