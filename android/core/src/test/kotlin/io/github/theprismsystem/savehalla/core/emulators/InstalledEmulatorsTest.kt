package io.github.theprismsystem.savehalla.core.emulators

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnknownNames
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals

class InstalledEmulatorsTest {
    private val definitions = DefinitionLoader.loadAll()
    private val dolphin = "org.dolphinemu.dolphinemu"
    private val dolphinCs = "com.joeyos.dolphinemu"
    private val ppsspp = "org.ppsspp.ppsspp"
    private val other = "com.example.otheremu"
    private val installed =
        mapOf(
            ppsspp to InstalledApp("1.19.3", "PPSSPP"),
            dolphin to InstalledApp("2512", "Dolphin Emulator"),
            other to InstalledApp("4.0", "Other"),
            "com.example.notes" to InstalledApp("1.0", "Notes"),
        )
    private val shipped = DefinitionLoader.loadAll()
    private val catalog = mapOf(other to "Other Emu", dolphin to "Dolphin (catalog)")

    private fun rows(
        settings: Settings = Settings(),
        facts: EmulatorFacts = EmulatorFacts(),
        apps: Map<String, InstalledApp> = installed,
    ) = InstalledEmulators.rows(apps, catalog, definitions, settings, facts)

    @Test
    fun supportedFirst() {
        val (supported, _) =
            rows(
                facts =
                    EmulatorFacts(
                        games = mapOf(dolphin to 4),
                        saveRoots =
                            mapOf(
                                dolphin to "/sdcard/Dolphin",
                            ),
                    ),
            )
        assertEquals(listOf("Dolphin", "PPSSPP"), supported.map { it.name })
        val first = supported.first()
        assertEquals("dolphin", first.definition?.id)
        assertEquals(
            EmulatorRow(first.definition, dolphin, "Dolphin", "2512", 4, "/sdcard/Dolphin", false, emptyList()),
            first,
        )
        assertEquals(null, supported[1].gameCount, "SaveHalla hasn't looked at it yet")
        assertEquals(null, supported[1].saveRoot)
    }

    @Test
    fun unsupportedInstalledListed() {
        val (_, unsupported) = rows()
        assertEquals(listOf(EmulatorRow(null, other, "Other Emu", "4.0", null, null, false, emptyList())), unsupported)
    }

    @Test
    fun notInstalledHidden() {
        val (supported, unsupported) = rows(apps = installed.filterKeys { it == ppsspp })
        assertEquals(listOf(ppsspp), supported.map { it.pkg })
        assertEquals(emptyList(), unsupported)
    }

    @Test
    fun watchedFromSettings() {
        val (supported, _) = rows(Settings(watched = setOf(ppsspp)))
        assertEquals(listOf(false, true), supported.map { it.watched })
    }

    /** An emulator that is off has what its last sync found, which may no longer be so. */
    @Test
    fun savesWithoutAGameAreThoseOfEmulatorsThatAreOn() {
        val records =
            SyncRecords(
                savesWithoutGame = mapOf(ppsspp to listOf("Daxter"), dolphin to listOf("GZLE")),
                savesOfOtherSystems = mapOf(ppsspp to listOf("Mario")),
            )
        val missing = mapOf(ppsspp to listOf("Patapon"), dolphin to listOf("Pikmin"))
        val facts = EmulatorFacts(withoutFile = missing, unknown = UnknownNames.inAll(records))
        val (supported, _) = rows(Settings(watched = setOf(ppsspp)), facts)
        assertEquals(
            listOf(UnknownNames(), UnknownNames(listOf("Daxter"), listOf("Mario"))),
            supported.map { it.unknown },
        )
        assertEquals(listOf(emptyList(), listOf("Patapon")), supported.map { it.withoutFile })
        assertEquals(UnknownNames(listOf("GZLE")), UnknownNames.inAll(records)[dolphin])
    }

    @Test
    fun anEmulatorWithoutASaveFolderYetIsNotSetUp() {
        val (supported, _) = rows(facts = EmulatorFacts(notSetUp = setOf(ppsspp)))
        assertEquals(listOf(false, true), supported.map { it.notSetUp })
    }

    @Test
    fun profilesShownOnlyWhenSeveral() {
        val (supported, _) =
            rows(
                facts =
                    EmulatorFacts(
                        profiles =
                            mapOf(
                                dolphin to listOf("0"),
                                ppsspp to listOf("1", "2"),
                            ),
                    ),
            )
        assertEquals(listOf(emptyList(), listOf("1", "2")), supported.map { it.profiles })
    }

    @Test
    fun gamesAreCountedForEachAppOnItsOwn() {
        fun game(
            path: String,
            vararg savedIn: String,
        ) = LocalGame(path, 1, 1, "gamecube", null, null, savedIn = savedIn.toSet())
        val games = listOf(game("/a.iso", dolphin), game("/b.rvz", dolphin, dolphinCs), game("/c.iso"))
        val synced = listOf(GameKey(dolphin, "/c.iso"), GameKey(dolphin, "/a.iso"), GameKey(dolphin, "/gone.iso"))
        val counts = InstalledEmulators.gameCounts(games, SyncRecords(synced.associateWith { GameRecord(1) }))
        assertEquals(mapOf(dolphin to 3, dolphinCs to 1), counts)
    }

    @Test
    fun anEmulatorWithoutSavesHasNoneOnceLookedAt() {
        val (supported, _) = rows(facts = EmulatorFacts(saveRoots = mapOf(ppsspp to "/sdcard")))
        assertEquals(listOf(null, 0), supported.map { it.gameCount })
    }

    @Test
    fun savesWithoutAGameFileAreNamed() {
        val (supported, _) =
            rows(
                Settings(watched = setOf(ppsspp)),
                facts =
                    EmulatorFacts(
                        withoutFile =
                            mapOf(
                                ppsspp to listOf("Daxter"),
                            ),
                    ),
            )
        assertEquals(listOf(emptyList(), listOf("Daxter")), supported.map { it.withoutFile })
    }

    @Test
    fun twoAppsOfOneEmulatorHaveTheirOwnNames() {
        val both = installed + (dolphinCs to InstalledApp("1", "Dolphin Emulator"))
        assertEquals(listOf("Dolphin", "DolphinCS", "PPSSPP"), rows(apps = both).first.map { it.name })
        // One without a name of its own in the definition goes by the name Android shows.
        val builds = mapOf("com.retroarch" to "RetroArch", "com.retroarch.aarch64" to "RetroArch (AArch64)")
        assertEquals(builds.values.toList(), builds.keys.map { InstalledEmulators.nameOf(it, shipped, builds::get) })
        val alike = builds.mapValues { "RetroArch" }
        assertEquals(
            alike.map { (pkg, name) -> "$name ($pkg)" },
            alike.keys.map { InstalledEmulators.nameOf(it, shipped, alike::get) },
        )
        assertEquals("Dolphin", InstalledEmulators.nameOf(dolphin, definitions) { null })
        assertEquals("com.example", InstalledEmulators.nameOf("com.example", definitions) { "Example" })
    }

    @Test
    fun emulatorThatSyncsWithRommItselfIsMarked() {
        val (supported, _) = rows(facts = EmulatorFacts(ownSync = setOf(ppsspp)))
        assertEquals(listOf(false, true), supported.map { it.syncsItself })
    }

    @Test
    fun theAppsOfOneFamilyHaveTheirOwnNames() {
        val ps2 = listOf("xyz.aethersx2.android", "com.armsx2", "com.armsx2.nightly")
        val expected = listOf("NetherSX2", "ARMSX2", "ARMSX2 Nightly")
        assertEquals(expected, ps2.map { InstalledEmulators.nameOf(it, shipped) { null } })
        assertEquals(expected, ps2.map { InstalledEmulators.nameOf(it, shipped) { pkg -> "Label $pkg" } })
        // Messages about its folders name the app too.
        assertEquals(expected, ps2.map { shipped.forPackage(it)?.name })
    }
}
