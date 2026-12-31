package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.definitions.sharingFolder
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.sync.Versions

/** Another emulator that can use a game's save, and what it [has] of the game now. */
data class ShareTarget(
    val pkg: String,
    val has: Has,
) {
    enum class Has { NO_SAVE, OWN_SAVE, SAME_SAVE }
}

/** Finds the emulators that can use the save of a game, from what the last syncs found. */
class ShareTargets(
    private val settings: Settings,
    private val records: SyncRecords,
    private val shares: ShareRecords,
    private val definitions: List<EmulatorDefinition>,
) {
    /** The emulators that can use the save that [game] has in [from], in the order of their package names. */
    fun of(
        game: LocalGame,
        from: String,
    ): List<ShareTarget> {
        val family = familyOf(game, from)
        val beside = definitions.sharingFolder(from, settings.watched, records.saveRoots)
        return settings.watched
            .filter { it !in beside && settings.backsUp(it) && it.canUse(game, family) }
            .sorted()
            .map { ShareTarget(it, hasOf(game, from, it)) }
    }

    /** When the save of the game at [path] in [pkg] last changed, as the last sync saw it. */
    fun changedAtMs(
        path: String,
        pkg: String,
    ): Long? = records.game(pkg, path)?.snapshot?.changedAtMs()

    private fun familyOf(
        game: LocalGame,
        from: String,
    ): Set<String> {
        val layout = Versions.layoutOf(from, game.path, records, definitions)
        val platform = game.platform
        val here = from !in game.onlyInRomm
        return if (!here ||
            layout == null ||
            platform == null
        ) {
            emptySet()
        } else {
            SaveFamilies.layoutsWith(layout, platform)
        }
    }

    private fun String.canUse(
        game: LocalGame,
        family: Set<String>,
    ): Boolean {
        val definition = definitions.forPackage(this)
        val layout = Versions.layoutOf(this, game.path, records, definitions) ?: definition?.layout
        // The core that will play it isn't known yet, but it can be one of the family's.
        val core = definition?.perCore == true && records.game(this, game.path) == null && family.size > 1
        return definition?.plays(game) == true &&
            GameKey(this, game.path) !in records.leftOut &&
            (core || layout in family)
    }

    private fun hasOf(
        game: LocalGame,
        from: String,
        pkg: String,
    ): ShareTarget.Has {
        val sharing = shares.sharing(game.path)
        return when {
            pkg in sharing && from in sharing -> ShareTarget.Has.SAME_SAVE
            pkg !in game.savedIn || pkg in game.onlyInRomm -> ShareTarget.Has.NO_SAVE
            GameKey(pkg, game.path) in records.withoutSave -> ShareTarget.Has.NO_SAVE
            else -> ShareTarget.Has.OWN_SAVE
        }
    }
}
