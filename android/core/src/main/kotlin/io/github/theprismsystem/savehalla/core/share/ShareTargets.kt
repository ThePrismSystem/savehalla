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

    /** The emulators that can use saves of [pkg], for one of its consoles or more. */
    fun partners(pkg: String): List<String> {
        val own = definitions.forPackage(pkg)
        val beside = definitions.sharingFolder(pkg, settings.watched, records.saveRoots)
        return settings.watched.filter { other ->
            val theirs = definitions.forPackage(other)
            other !in beside && own != null && theirs != null && own.sharesWith(theirs)
        }
    }

    private fun EmulatorDefinition.sharesWith(other: EmulatorDefinition): Boolean =
        platforms.any { console ->
            val family = SaveFamilies.layoutsWith(layout, console)
            val theirs = SaveFamilies.layoutsWith(other.layout, console)
            // RetroArch has the layout of the core that plays the game, so a console with a family is enough.
            val known = if (perCore) theirs else family
            console in other.platforms &&
                if (perCore || other.perCore) known.size > 1 else other.layout in family
        }

    /** The emulators that have a save of the game at [path], as [from] does. */
    fun playing(
        path: String,
        from: String,
    ): Set<String> =
        records.games.keys
            .filter { it.path == path && it.pkg in settings.watched }
            .map { it.pkg }
            .toSet() + from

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

    /** Whether the last syncs of both found the same save, as after a single copy. */
    private fun isSame(
        path: String,
        from: String,
        pkg: String,
    ): Boolean {
        val saves = listOfNotNull(records.game(from, path), records.game(pkg, path))
        val hashes = saves.filterNot { it.putBackHere }.mapNotNull { it.contentHash }
        return hashes.size == 2 && hashes.distinct().size == 1
    }

    private fun hasOf(
        game: LocalGame,
        from: String,
        pkg: String,
    ): ShareTarget.Has {
        val sharing = shares.sharing(game.path)
        return when {
            pkg !in game.savedIn || pkg in game.onlyInRomm -> ShareTarget.Has.NO_SAVE
            GameKey(pkg, game.path) in records.withoutSave -> ShareTarget.Has.NO_SAVE
            (pkg in sharing && from in sharing) || isSame(game.path, from, pkg) -> ShareTarget.Has.SAME_SAVE
            else -> ShareTarget.Has.OWN_SAVE
        }
    }
}
