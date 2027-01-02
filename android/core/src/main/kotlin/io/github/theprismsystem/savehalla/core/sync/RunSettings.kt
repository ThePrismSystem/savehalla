package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.ListedCards
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.definitions.DolphinCards
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.IniFile
import io.github.theprismsystem.savehalla.core.definitions.NetherSx2Games
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.isDolphinSettingsOf
import io.github.theprismsystem.savehalla.core.definitions.preferenceValue
import io.github.theprismsystem.savehalla.core.definitions.readOptions
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import java.nio.file.Files

/** The run as sigil needs it: the root's files and the options the definition reads for [games]. */
internal suspend fun EmulatorDefinition.runOf(
    pkg: String,
    root: String,
    snapshot: SaveSnapshot,
    access: SaveRootAccess,
    games: List<GameTarget>,
): EmulatorRun {
    val definition = this
    val optionTexts =
        definition.options
            .map { it.setting.file }
            .distinct()
            .associateWith {
                access.readSettings(it, pkg, root = root)
            }
    val profile =
        definition.profileFrom?.let { source ->
            access.readSettings(source.file, pkg, root = root)?.let(source::value)
        }
    val gameSettings = access.gameSettings(definition, pkg, root)
    val options = definition.readOptions { optionTexts[it] }
    val moves = definition.gameSettings?.moves.orEmpty()
    val gameFiles =
        gameSettings.values
            .map(IniFile::parse)
            .flatMap { ini ->
                val card = if (definition.dolphinCards == null) emptyList() else DolphinCards.ofGame(listOf(ini)).values
                moves.mapNotNull { move -> ini[move.section]?.get(move.key)?.let { move.below(root, it) } } + card
            }.distinct()
            .filter { access.exists(it) }
            .toSet()
    val ownCards =
        definition.ownCards?.let { own ->
            access.readSettings(own.file, pkg, root = root)?.let { preferenceValue(it, own.key) }
        } == "true"
    return EmulatorRun(
        pkg,
        definition,
        root,
        snapshot.listing,
        options,
        profile,
        gameSettings = gameSettings,
        gameFiles = gameFiles,
        ownCards = ownCards,
        foldsCase = ListedCards.otherSpelling(snapshot.listing)?.let { access.exists("$root/$it") } == true,
        shippedSettings = access.shippedSettings(definition, pkg, games),
        gamePreferences =
            definition.gamePreferences
                ?.let { own ->
                    access.readSettings(own.file, pkg)?.let(own::read)
                }.orEmpty(),
    )
}

/** The definition's per-game settings files below [root], name to text. */
internal suspend fun SaveRootAccess.gameSettings(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
): Map<String, String> {
    val own = definition.gameSettings ?: return emptyMap()
    val files =
        if (own.sectionsIn == null) {
            settingsFiles("$root/${own.folder}")
        } else {
            val text = readSettings(own.sectionsIn, pkg, root = root).orEmpty()
            IniFile.gameSections(text).mapKeys { "${it.key}.ini" }
        }
    val list = own.gameList?.takeIf { files.isNotEmpty() }?.let { PathTemplate.resolve(it, pkg) }
    return if (list != null && exists(list)) {
        NetherSx2Games.named(files, NetherSx2Games.serials(readBytes(list)))
    } else {
        files
    }
}

/** The INI files directly in [folder], name to text. */
internal suspend fun SaveRootAccess.settingsFiles(folder: String): Map<String, String> =
    textsIn(folder) { !it.isDirectory && it.path.endsWith(".ini") }

/** The text of each file directly in [folder] that is [wanted], by its name. */
private suspend fun SaveRootAccess.textsIn(
    folder: String,
    wanted: (FileEntry) -> Boolean,
): Map<String, String> =
    entriesIn(folder)
        .filter(wanted)
        .mapNotNull { entry -> readText("$folder/${entry.path}")?.let { entry.path to it } }
        .toMap()

private suspend fun SaveRootAccess.readBytes(path: String): ByteArray {
    val copy = Files.createTempFile("settings", null).toFile()
    return try {
        copy(path, copy)
        copy.readBytes()
    } finally {
        copy.delete()
    }
}

/** The settings files the emulator ships for [games]: Dolphin has some two thousand, so only theirs are read. */
private suspend fun SaveRootAccess.shippedSettings(
    definition: EmulatorDefinition,
    pkg: String,
    games: List<GameTarget>,
): Map<String, String> {
    val folder = definition.gameSettings?.shipped?.let { PathTemplate.resolve(it, pkg) } ?: return emptyMap()
    val ids = games.mapNotNull { it.game.identity }.toSet()
    return textsIn(folder) { entry -> ids.any { isDolphinSettingsOf(entry.path, it) } }
}
