package io.github.theprismsystem.savehalla.core.share

/** What to do so that the emulators of a game have one save. */
sealed interface ShareStep {
    data object Nothing : ShareStep

    /** The save of [from] is the game's. Those in [to] get it. The others have it. */
    data class Copy(
        val from: String,
        val to: List<String>,
    ) : ShareStep

    /** These have different saves, and only the player knows which one to keep. */
    data class Ask(
        val choices: List<String>,
    ) : ShareStep
}

/**
 * Decides over [now], the hash of the save each emulator has, or null where it has none. Emulators that are open
 * or can't be read aren't in it. [known] is what they had before, and [answer] the emulator the player chose.
 *
 * A save counts as newer only when its emulator had the last shared one before. Any other save that differs is one
 * the player has to weigh, such as that of an emulator just turned on, or one that missed the last copy.
 */
fun decideShare(
    now: Map<String, String?>,
    known: SharedSave?,
    answer: String? = null,
): ShareStep {
    val saves = now.mapNotNull { (pkg, hash) -> hash?.let { pkg to it } }.toMap()
    val sides = saves.keys.groupBy { sideOf(it, saves.getValue(it), known) }
    val holders = sides[Side.HOLDS].orEmpty()
    val newer = sides[Side.NEWER].orEmpty()
    val others = (newer + sides[Side.OTHER].orEmpty()).distinctBy(saves::getValue)
    return when {
        answer != null && answer in saves -> copyOf(answer, now, holders)
        others.isEmpty() -> holders.firstOrNull()?.let { copyOf(it, now, holders) } ?: ShareStep.Nothing
        others.size == 1 && newer.isNotEmpty() -> copyOf(newer.first(), now, holders)
        others.size > 1 -> ShareStep.Ask(others)
        holders.isNotEmpty() -> ShareStep.Ask(holders.take(1) + others)
        // The emulator with the shared save is open.
        known != null && !now.keys.containsAll(known.members.keys) -> ShareStep.Nothing
        else -> copyOf(others.first(), now, holders)
    }
}

/** Sigil could give one save another hash in another layout, so all [holders] of the shared save have it. */
private fun copyOf(
    source: String,
    now: Map<String, String?>,
    holders: List<String>,
) = ShareStep.Copy(
    source,
    now.keys.filterNot { now[it] == now[source] || (source in holders && it in holders) },
)

/** Whether [hash], the save [pkg] has, is the one that all are to have. */
internal fun SharedSave?.isHeldBy(
    pkg: String,
    hash: String?,
): Boolean = hash != null && sideOf(pkg, hash, this) == Side.HOLDS

private enum class Side { HOLDS, NEWER, OTHER, BEHIND }

private fun sideOf(
    pkg: String,
    hash: String,
    known: SharedSave?,
): Side {
    val member = known?.members?.get(pkg)
    val current = member?.version == known?.version
    return when {
        known == null -> Side.OTHER
        hash == known.hash -> Side.HOLDS
        member?.hash == hash -> if (current) Side.HOLDS else Side.BEHIND
        member != null && current -> Side.NEWER
        else -> Side.OTHER
    }
}
