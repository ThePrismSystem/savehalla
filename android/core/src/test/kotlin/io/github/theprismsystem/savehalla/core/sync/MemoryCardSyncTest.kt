package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsFiles
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsNaming
import io.github.theprismsystem.savehalla.core.definitions.SettingFormat
import io.github.theprismsystem.savehalla.core.definitions.duckStationWithPreferencesInRoot
import io.github.theprismsystem.savehalla.core.definitions.writePreferences
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

/** Syncs of emulators that keep saves on memory cards: finding a game's card, moved cards, and damaged ones. */
class MemoryCardSyncTest : EmulatorSyncFixture() {
    @Test
    fun glanceFindsAGameOnItsMemoryCard() {
        val duckstation = duckstationWithACard()
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        val seen = runBlocking { glanceSync(listOf(duckstation)).glance("com.github.stenzek.duckstation", access).seen }
        assertEquals(
            setOf("memcards/Final Fantasy VII_1.mcd"),
            seen
                .single()
                .plan.entries.values
                .flatMap { it.keys }
                .toSet(),
        )
    }

    private fun duckstationWithACard(): EmulatorDefinition {
        val station = File(dir, "duckstation").apply { mkdirs() }
        val chd = File(games, "Final Fantasy VII (Disc 1).chd").apply { writeText("ff7") }
        identities[chd.name] = GameIdentity("psx", "SCUS-94163", "SCUS-94163", "SCUS-94163", 0)
        roms = mutableListOf(rom(11, "SCUS-94163", platform = "psx"))
        write("memcards/Final Fantasy VII_1.mcd", under = station)
        cards["memcards/Final Fantasy VII_1.mcd"] = listOf("SCUS-94163")
        settings.update { it.copy(watched = setOf("com.github.stenzek.duckstation")) }
        return EmulatorDefinition(
            "duckstation",
            "DuckStation",
            listOf("com.github.stenzek.duckstation"),
            "duckstation",
            listOf("psx"),
            mapOf("psx" to listOf("chd")),
            listOf(station.path),
            cardsNamedByTitle = true,
        )
    }

    @Test
    fun duckStationReadsAGamesCardTypeFromItsMovedSettingsFolder() {
        val station = File(dir, "duckstation")
        val moved = File(dir, "sd/gamesettings").apply { mkdirs() }
        val duckstation = duckStationWithPreferencesInRoot().copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        writePreferences(station, "MemoryCards/Card1Type" to "PerGameTitle", "Folders/GameSettings" to moved.path)
        File(moved, "SCUS-94163.ini").writeText("[MemoryCards]\nCard1Type = Shared\n")
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        assertEquals("Shared", requests.single().options["Card1Type"])
    }

    @Test
    fun duckStationFindsItsCardInAMovedFolder() {
        val station = File(dir, "duckstation")
        val moved = File(dir, "sd/cards").apply { mkdirs() }
        val duckstation = duckStationWithPreferencesInRoot().copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        File(station, "memcards/Final Fantasy VII_1.mcd").delete()
        cards.remove("memcards/Final Fantasy VII_1.mcd")
        writePreferences(station, "MemoryCards/Directory" to moved.path)
        val card = File(moved, "Final Fantasy VII_1.mcd").apply { writeText("card") }
        // Sigil reads the card where it really is.
        cards[card.path] = listOf("SCUS-94163")
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        assertEquals(moved.path, requests.single().redirects["memcards"])
    }

    @Test
    fun duckStationGameUsesTheSharedCardItsSettingsName() {
        val station = File(dir, "duckstation")
        val duckstation = duckStationWithPreferencesInRoot().copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        File(station, "memcards/Final Fantasy VII_1.mcd").delete()
        cards.remove("memcards/Final Fantasy VII_1.mcd")
        val own = File(dir, "sd/ff7.mcd").apply { parentFile.mkdirs() }.apply { writeText("card") }
        cards[own.path] = listOf("SCUS-94163")
        write("gamesettings/SCUS-94163.ini", "[MemoryCards]\nCard1Type = Shared\nCard1Path = ${own.path}\n", station)
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        // Sigil reads a shared card by its usual name. For this game that is the card its settings
        // name.
        val request = requests.single()
        assertEquals("Shared", request.options["Card1Type"])
        assertEquals(own.path, request.redirects["memcards/shared_card_1.mcd"])
    }

    @Test
    fun duckStationListsTheSharedCardAGameNamesForThatGame() {
        val station = File(dir, "duckstation")
        val duckstation = duckStationWithPreferencesInRoot().copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        File(station, "memcards/Final Fantasy VII_1.mcd").delete()
        cards.remove("memcards/Final Fantasy VII_1.mcd")
        val own = File(dir, "sd/ff7.mcd").apply { parentFile.mkdirs() }.apply { writeText("card") }
        cards[own.path] = listOf("SCUS-94163")
        write("gamesettings/SCUS-94163.ini", "[MemoryCards]\nCard1Type = Shared\nCard1Path = ${own.path}\n", station)
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        // Sigil finds a card through the listing, and no shared card is in the card folder.
        assertContains(requests.single().listing, "memcards/shared_card_1.mcd")
    }

    @Test
    fun duckStationGameWhoseOwnCardIsMissingGetsNoSharedCard() {
        val station = File(dir, "duckstation")
        val duckstation = duckStationWithPreferencesInRoot().copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        File(station, "memcards/Final Fantasy VII_1.mcd").delete()
        cards.remove("memcards/Final Fantasy VII_1.mcd")
        write("memcards/shared_card_1.mcd", under = station)
        cards["memcards/shared_card_1.mcd"] = listOf("SCUS-94163")
        write("gamesettings/SCUS-94163.ini", "[MemoryCards]\nCard1Type = Shared\nCard1Path = /sd/gone.mcd\n", station)
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        // The game plays its own card, which isn't there yet: the everyday shared card isn't its own.
        assertFalse("memcards/shared_card_1.mcd" in requests.single().listing)
    }

    @Test
    fun armsx2GameOnItsOwnCardUsesIt() {
        assertEquals("SCUS-97199.ps2", armsx2Slot1(perGame = true))
    }

    @Test
    fun armsx2GamesShareTheCardItsSettingsName() {
        // PCSX2-Android.ini names the card of the game ARMSX2 ran last.
        assertEquals("mcd001.ps2", armsx2Slot1(perGame = false))
    }

    /** The card in slot 1 sigil gets for an ARMSX2 game, with per-game cards on if [perGame]. */
    private fun armsx2Slot1(perGame: Boolean): String? {
        val data = File(dir, "armsx2").apply { mkdirs() }
        val pcsx2 = DefinitionLoader.loadAll().single { it.id == "armsx2" }
        // The preferences are in ARMSX2's private folder. Here they are beside its data.
        val prefs = "{root}/ARMSX2.xml"
        val armsx2 =
            pcsx2.copy(
                saveRoot = listOf(data.path),
                options =
                    pcsx2.options.map {
                        val isObject = it.setting.format == SettingFormat.PREFS_OBJECT
                        if (isObject) it.copy(setting = it.setting.copy(file = prefs)) else it
                    },
                ownCards = pcsx2.ownCards?.copy(file = prefs),
            )
        val global = "{&quot;memoryCardSlot1Filename&quot;:&quot;mcd001.ps2&quot;}"
        write(
            "ARMSX2.xml",
            "<map><string name=\"config.global\">$global</string>" +
                "<boolean name=\"memcard.perGame\" value=\"$perGame\" /></map>",
            data,
        )
        write("PCSX2-Android.ini", "[MemoryCards]\nSlot1_Filename = SLES-50001.ps2\n", data)
        val iso = File(games, "Ratchet & Clank.iso").apply { writeText("rc") }
        identities[iso.name] = GameIdentity("ps2", "SCUS-97199", "SCUS-97199", "SCUS-97199", 0)
        roms = mutableListOf(rom(12, "SCUS-97199", platform = "ps2"))
        write("memcards/SCUS-97199.ps2", under = data)
        cards["memcards/SCUS-97199.ps2"] = listOf("SCUS-97199")
        settings.update { it.copy(watched = setOf("com.armsx2")) }
        sync(listOf(armsx2), forPackage = "com.armsx2")
        return requests.single().options["Slot1_Filename"]
    }

    @Test
    fun duckStationGameCardNamedByItselfIsInTheCardFolder() {
        val station = File(dir, "duckstation")
        assertEquals("${station.path}/memcards/ff7.mcd", sharedCardOfAGame(station, moved = null))
    }

    @Test
    fun duckStationGameCardNamedByItselfIsInTheMovedCardFolder() {
        val moved = File(dir, "sd/cards").apply { mkdirs() }
        assertEquals("${moved.path}/ff7.mcd", sharedCardOfAGame(File(dir, "duckstation"), moved))
    }

    /** The shared card FF7 gets when its settings name `ff7.mcd`, with the card folder at [moved] if not null. */
    private fun sharedCardOfAGame(
        station: File,
        moved: File?,
    ): String? {
        val duckstation = duckStationWithPreferencesInRoot().copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        File(station, "memcards/Final Fantasy VII_1.mcd").delete()
        cards.clear()
        val folder = moved ?: File(station, "memcards")
        val card = File(folder, "ff7.mcd").apply { writeText("card") }
        cards[if (moved == null) "memcards/ff7.mcd" else card.path] = listOf("SCUS-94163")
        moved?.let { writePreferences(station, "MemoryCards/Directory" to it.path) }
        write("gamesettings/SCUS-94163.ini", "[MemoryCards]\nCard1Type = Shared\nCard1Path = ff7.mcd\n", station)
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        return requests.single().redirects["memcards/shared_card_1.mcd"]
    }

    @Test
    fun unreadableCardStopsTheRunBeforeAnyPull() {
        val duckstation = duckstationWithACard()
        val station = "com.github.stenzek.duckstation"
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        sync(listOf(duckstation), forPackage = station, twoWay = twoWay())
        remoteSaves =
            listOf(RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 11, "duckstation", "dev-2"))
        unreadableCards += "memcards/Final Fantasy VII_1.mcd"
        // Read as holding no games, the card's games would look saveless and be pulled over.
        assertFailsWith<IOException> { sync(listOf(duckstation), forPackage = station, twoWay = twoWay()) }
        assertEquals(emptyList(), restored)
    }

    @Test
    fun damagedCardBacksUpTheRestWithoutPulls() {
        val duckstation = duckstationWithACard()
        val station = "com.github.stenzek.duckstation"
        val crash = File(games, "Crash Bandicoot.chd").apply { writeText("crash") }
        identities[crash.name] = GameIdentity("psx", "SCUS-94900", "SCUS-94900", "SCUS-94900", 0)
        roms.add(rom(12, "SCUS-94900", platform = "psx"))
        write("memcards/Crash Bandicoot_1.mcd", under = File(dir, "duckstation"))
        cards["memcards/Crash Bandicoot_1.mcd"] = listOf("SCUS-94900")
        damagedCards += "memcards/Final Fantasy VII_1.mcd"
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        remoteSaves =
            listOf(RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 11, "duckstation", "dev-2"))
        // Retrying wouldn't mend the card, and stopping would leave every other game unbacked.
        val result = assertIs<SyncResult.Ran>(sync(listOf(duckstation), forPackage = station, twoWay = twoWay()))
        assertEquals(listOf(12), saves.map { it.romId })
        // Read as holding no games, the card's games would look saveless and be pulled over.
        assertEquals(emptyList(), restored)
        assertContains(checkNotNull(result.fallback), "memcards/Final Fantasy VII_1.mcd")
    }

    @Test
    fun cardNamedByTitleGivesTheTitleAsContentPath() {
        sync(listOf(duckstationWithACard()), forPackage = "com.github.stenzek.duckstation")
        assertEquals("Final Fantasy VII.cue", requests.single().contentPath)
    }

    /** Disc 2 has a serial of its own, but the game saves under disc 1's. */
    @Test
    fun discsKeptAsSeparateFilesSyncAsOneGame() {
        val duckstation = duckstationWithACard()
        val station = "com.github.stenzek.duckstation"
        val first = File(games, "Final Fantasy VII (Disc 1).chd")
        val second = File(games, "Final Fantasy VII (Disc 2).chd").apply { writeText("ff7 disc 2") }
        identities[second.name] = GameIdentity("psx", "SCUS-94164", "SCUS-94164", "SCUS-94164", 0)
        roms = mutableListOf(rom(11, "SCUS-94163", platform = "psx").copy(name = "Final Fantasy VII", fsName = "ff7"))
        stores.answers.update { it.with(first.path, 11).with(second.path, 11) }
        val later = Conflict(second.path, 11, station)
        records.update {
            it.copy(
                games = mapOf(GameKey(station, second.path) to GameRecord(11)),
                conflicts = mapOf(later.key to later),
            )
        }
        sync(listOf(duckstation), forPackage = station)
        val request = requests.single()
        assertEquals(listOf("SCUS-94163", "SCUS-94164"), request.discIds)
        assertEquals("Final Fantasy VII.cue", request.contentPath)
        // Disc 2 asked for a save of its own before, at every sync.
        assertEquals(setOf(GameKey(station, first.path)), records.read().games.keys)
        assertEquals(emptyMap(), records.read().conflicts)
        val glances = runBlocking { glanceSync(listOf(duckstation)).glance(station, access) }
        assertEquals(
            first.path,
            glances.seen
                .single()
                .targetOf(second.path)
                ?.game
                ?.path,
        )
    }

    @Test
    fun aGlanceSaysWhyItIsMissing() {
        val duckstation = duckstationWithACard()
        val station = "com.github.stenzek.duckstation"
        sync(listOf(duckstation), forPackage = station)
        damagedCards += "memcards/Final Fantasy VII_1.mcd"
        val damaged = runBlocking { glanceSync(listOf(duckstation)).glance(station, access) }
        assertEquals("SaveHalla can't read the memory card memcards/Final Fantasy VII_1.mcd.", damaged.problem)
        truncateWalks = true
        val cut = runBlocking { glanceSync(listOf(duckstation)).glance(station, access) }
        assertEquals("SaveHalla couldn't read every file in ${File(dir, "duckstation").path}.", cut.problem)
        assertEquals(emptyList(), cut.seen)
    }

    @Test
    fun duckStationPlaysTheSharedCardItsPreferencesName() {
        val station = File(dir, "duckstation")
        val duckstation = duckStationWithPreferencesInRoot().copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        File(station, "memcards/Final Fantasy VII_1.mcd").delete()
        cards.clear()
        val card = File(station, "memcards/duckstation-saves.mcd").apply { writeText("card") }
        cards["memcards/duckstation-saves.mcd"] = listOf("SCUS-94163")
        writePreferences(station, "MemoryCards/Card1Type" to "Shared", "MemoryCards/Card1Path" to card.name)
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        val request = requests.single()
        assertEquals("Shared", request.options["Card1Type"])
        assertEquals(card.path, request.redirects["memcards/shared_card_1.mcd"])
    }

    /** Its settings file, edited by hand, gives the game a card that no other game uses. */
    @Test
    fun aDolphinGameUsesTheCardItsOwnSettingsName() {
        val own = File(dir, "sd/sunshine.USA.raw").apply { parentFile.mkdirs() }.apply { writeText("card") }
        cards[own.path] = listOf("47534845")
        write("GC/MemoryCardA.USA.raw", "the other games' card")
        cards["GC/MemoryCardA.USA.raw"] = listOf("47534845")
        write("GameSettings/GSHE01.ini", "[Core]\nMemcardAPath = \"${own.path}\"\n")
        val dolphin = dolphin.copy(gameSettings = GameSettingsFiles("GameSettings", GameSettingsNaming.DOLPHIN))
        val withCards = dolphin.copy(dolphinCards = "{root}/Config/Dolphin.ini")
        sync(listOf(withCards))
        val request = requests.single()
        assertEquals(own.path, request.redirects["GC/MemoryCardA.USA.raw"])
        assertContains(request.listing, "GC/MemoryCardA.USA.raw")
        assertFalse("GC/MemoryCardA.EUR.raw" in request.listing)
    }
}
