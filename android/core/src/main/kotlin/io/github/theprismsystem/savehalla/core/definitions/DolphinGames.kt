package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.GameIdentity

/** The sections of a game's own settings that [section] of the emulator's settings can be in. */
internal fun EmulatorDefinition.ownSections(section: String?): List<String> =
    if (gameSettings?.naming == GameSettingsNaming.DOLPHIN && section == "Core") {
        DolphinCards.CORE
    } else {
        listOf(section.orEmpty())
    }

/** Whether [name] is a settings file Dolphin reads for [game]. A mod can have the ID of its game and another maker. */
fun isDolphinSettingsOf(
    name: String,
    game: GameIdentity,
): Boolean {
    val id = game.saveId
    val maker = game.maker?.let(Regex::escape) ?: "[A-Z0-9]{2}"
    return id.length >= PREFIX &&
        (
            name == "${id.take(1)}.ini" ||
                name == "${id.take(PREFIX)}.ini" ||
                Regex("${Regex.escape(id)}$maker\\.ini").matches(name)
        )
}

/** Dolphin's per-game settings for every region of a game are named after the ID's first three characters. */
private const val PREFIX = 3

/**
 * The folders with the GameCube saves of [game] alone that its own Dolphin settings name, by where the layout has
 * them.
 */
fun EmulatorDefinition.gameFolders(
    files: Map<String, String>,
    game: GameIdentity,
): Map<String, String> = if (dolphinCards == null) emptyMap() else DolphinCards.folderOfGame(ownSettings(files, game))
