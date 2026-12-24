package io.github.theprismsystem.savehalla.core.emulators

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals

class InstalledEmulatorsTest {
    private val definitions = DefinitionLoader.loadAll()
    private val dolphin = "org.dolphinemu.dolphinemu"
    private val ppsspp = "org.ppsspp.ppsspp"
    private val other = "com.example.otheremu"
    private val installed = mapOf(ppsspp to "1.19.3", dolphin to "2512", other to "4.0", "com.example.notes" to "1.0")
    private val catalog = mapOf(other to "Other Emu", dolphin to "Dolphin (catalog)")

    private fun rows(
        settings: Settings = Settings(),
        facts: EmulatorFacts = EmulatorFacts(),
        apps: Map<String, String> = installed,
    ) = InstalledEmulators.rows(apps, catalog, definitions, settings, facts)

    @Test
    fun supportedFirst() {
        val (supported, _) =
            rows(
                facts =
                    EmulatorFacts(
                        games = mapOf("dolphin" to 4),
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
        assertEquals(0, supported[1].gameCount)
        assertEquals(null, supported[1].saveRoot)
    }

    @Test
    fun unsupportedInstalledListed() {
        val (_, unsupported) = rows()
        assertEquals(listOf(EmulatorRow(null, other, "Other Emu", "4.0", 0, null, false, emptyList())), unsupported)
    }

    @Test
    fun notInstalledHidden() {
        val (supported, unsupported) = rows(apps = mapOf(ppsspp to "1.19.3"))
        assertEquals(listOf(ppsspp), supported.map { it.pkg })
        assertEquals(emptyList(), unsupported)
    }

    @Test
    fun watchedFromSettings() {
        val (supported, _) = rows(Settings(watched = setOf(ppsspp)))
        assertEquals(listOf(false, true), supported.map { it.watched })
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
    fun gameCountsByDefinition() {
        fun game(
            path: String,
            platform: String?,
        ) = LocalGame(path, 1, 1, platform, null, null)
        val index =
            LibraryIndex(
                listOf(game("/a.iso", "gamecube"), game("/b.rvz", "wii"), game("/c.cso", "psp"), game("/d", null)),
            )
        val counts = InstalledEmulators.gameCounts(index, definitions)
        assertEquals(2, counts["dolphin"])
        assertEquals(1, counts["ppsspp"])
        assertEquals(null, counts["azahar"])
    }

    @Test
    fun bananaNativeCountsSwitchTwoGames() {
        // Banana Native plays switch-2; the library reads its games as switch.
        val index = LibraryIndex(listOf(LocalGame("/s/game.nsp", 1, 1, "switch", null, null)))
        assertEquals(1, InstalledEmulators.gameCounts(index, definitions)["banana-native"])
    }

    @Test
    fun emulatorThatSyncsWithRommItselfIsMarked() {
        val (supported, _) = rows(facts = EmulatorFacts(ownSync = setOf(ppsspp)))
        assertEquals(listOf(false, true), supported.map { it.syncsItself })
    }
}
