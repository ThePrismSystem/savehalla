package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlinx.serialization.Serializable

/**
 * The save [name], as sigil spells it, on the card that the [platform]'s games share in the emulator [pkg]. Each of
 * RetroArch's cores, here its [layout], has a card of its own.
 */
@Serializable
data class CardSave(
    val pkg: String,
    val layout: String,
    val platform: String,
    val name: String,
)

/** The save's name without the padding that some cards keep. */
val CardSave.shownName: String get() = name.trim(' ', '_').ifEmpty { name }

/** The player's answer to which game [save] is from: that at [path], or null for none of theirs. */
@Serializable
data class CardClaim(
    val save: CardSave,
    val path: String?,
)

/** The saves the player gave the game at [path] on the shared card of [layout]. */
fun SyncRecords.claimedBy(
    pkg: String,
    layout: String,
    path: String,
): List<String> =
    cardClaims.filter { it.path == path && it.save.pkg == pkg && it.save.layout == layout }.map { it.save.name }

/**
 * Notes the saves on [platform]'s card in [layout] that sigil gave no game, but those the player told of. They
 * replace the ones noted before, unless they are only [more] of them.
 */
fun SyncRecords.withUnclaimed(
    pkg: String,
    layout: String,
    platform: String,
    names: List<String>,
    more: Boolean = false,
): SyncRecords {
    val told = cardClaims.map { it.save }.toSet()
    val now = names.map { CardSave(pkg, layout, platform, it) }.filter { it !in told }
    val others =
        unclaimed.filterNot { !more && it.pkg == pkg && it.layout == layout && it.platform == platform }
    val next = (others + now).distinct()
    return if (next == unclaimed) this else copy(unclaimed = next)
}

/**
 * Keeps that [save] is from the game at [path], or from none of the player's for null. The game that has it now
 * and the one that had it are looked at again, as their files are the same as before.
 */
fun SyncRecords.withClaim(
    save: CardSave,
    path: String?,
): SyncRecords {
    val before = cardClaims.firstOrNull { it.save == save }?.path
    val again = setOfNotNull(path, before).map { GameKey(save.pkg, it) }
    return copy(
        unclaimed = unclaimed - save,
        cardClaims = cardClaims.filterNot { it.save == save } + CardClaim(save, path),
        games =
            games.mapValues { (key, record) ->
                if (key !in again) return@mapValues record
                record.copy(snapshot = record.snapshot.filterKeys { !SaveLocator.isSharedVolume(it) })
            },
    )
}

/**
 * The [games] that [save] can be from: those a sync looked for on its card, so an answer backs the save up. The
 * last played comes first, then by name.
 */
fun SyncRecords.ownersFor(
    save: CardSave,
    games: List<LocalGame>,
): List<LocalGame> {
    val played = lastPlayed[save.pkg].orEmpty()
    return games
        .filter { it.platform == save.platform && usesCard(GameKey(save.pkg, it.path), save.layout) }
        .sortedWith(
            compareBy<LocalGame> { played.indexOf(it.path).takeIf { at -> at >= 0 } ?: played.size }
                .thenBy { stemOf(it.path).lowercase() },
        )
}

private fun SyncRecords.usesCard(
    key: GameKey,
    layout: String,
): Boolean =
    withoutSave[key] == layout ||
        games[key]?.let { it.layout == layout && it.snapshot.keys.any(SaveLocator::isSharedVolume) } == true

/** The answers that back nothing up: those for none of the player's games, or a game that hasn't synced. */
val SyncRecords.idleClaims: List<CardSave>
    get() = cardClaims.filter { it.path == null || GameKey(it.save.pkg, it.path) !in games }.map { it.save }
