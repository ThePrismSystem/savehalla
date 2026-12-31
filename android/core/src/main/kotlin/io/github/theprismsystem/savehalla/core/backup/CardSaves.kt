package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlinx.serialization.Serializable

/** The save [name] on the card that the [platform]'s games share in the emulator [pkg], as sigil spells it. */
@Serializable
data class CardSave(
    val pkg: String,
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

/** The saves of [platform] that the game at [path] has on a shared card, as the player said. */
fun SyncRecords.claimedBy(
    pkg: String,
    platform: String?,
    path: String,
): List<String> =
    cardClaims.filter { it.path == path && it.save.pkg == pkg && it.save.platform == platform }.map { it.save.name }

/** Notes the saves on [platform]'s shared card that sigil gave no game, but those the player told of. */
fun SyncRecords.withUnclaimed(
    pkg: String,
    platform: String,
    names: List<String>,
): SyncRecords {
    val told = cardClaims.map { it.save }.toSet()
    val now = names.distinct().map { CardSave(pkg, platform, it) }.filter { it !in told }
    val next = unclaimed.filterNot { it.pkg == pkg && it.platform == platform } + now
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

/** The [games] that [save] can be from: those of its platform, the last played first, then by name. */
fun SyncRecords.ownersFor(
    save: CardSave,
    games: List<LocalGame>,
): List<LocalGame> {
    val played = lastPlayed[save.pkg].orEmpty()
    return games
        .filter { it.platform == save.platform }
        .sortedWith(
            compareBy<LocalGame> { played.indexOf(it.path).takeIf { at -> at >= 0 } ?: played.size }
                .thenBy { stemOf(it.path).lowercase() },
        )
}
