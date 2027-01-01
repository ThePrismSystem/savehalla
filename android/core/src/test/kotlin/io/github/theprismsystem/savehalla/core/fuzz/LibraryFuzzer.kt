package io.github.theprismsystem.savehalla.core.fuzz

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.DolphinCards
import io.github.theprismsystem.savehalla.core.definitions.DolphinNands
import io.github.theprismsystem.savehalla.core.definitions.IniFile
import io.github.theprismsystem.savehalla.core.filesaves.FileSavePlanner
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.RetroArchConfig
import io.github.theprismsystem.savehalla.core.retroarch.RetroArchHistory
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import kotlinx.coroutines.runBlocking
import java.io.IOException

/**
 * Jazzer's target for the files that say which core plays a game and where its save goes: RetroArch's
 * settings, history and playlists, WatermelonDS's preferences, and a Dolphin game's own settings. Only
 * an IOException, whose message a sync reports, may come out of any text.
 */
object LibraryFuzzer {
    private const val ROOT = "/storage/emulated/0/RetroArch"
    private val melon = DefinitionLoader.loadAll().first { it.fileSaves != null }
    private val game =
        LocalGame("$ROOT/Kart (USA).nds", 1, 1, "nds", GameIdentity("nds", "AMCE", "AMCE", "AMCE", 0), null)

    @JvmStatic
    fun fuzzerTestOneInput(input: ByteArray) {
        val text = input.decodeToString()
        val config = RetroArchConfig.parse(text, ROOT, "/data/user/0/com.retroarch")
        config.saves.folderFor(game.path, "mGBA")
        config.states.folderFor(game.path, "mGBA")
        RetroArchHistory.cores(text)
        RetroArchHistory.libraryName("mgba", text)
        IniFile.parse(text)
        DolphinCards.redirects(text)
        DolphinNands.named(mapOf("GZLE01.ini" to text)).forEach { (id, nand) ->
            DolphinNands.redirects(id, nand, null)
        }
        try {
            val access =
                object : SaveRootAccess by LocalRootAccess() {
                    override suspend fun readText(path: String) = text
                }
            runBlocking { FileSavePlanner(access, melon, melon.packages.first()).plan(listOf(game)) }
        } catch (_: IOException) {
            // What a sync reports and stops at.
        }
    }
}
