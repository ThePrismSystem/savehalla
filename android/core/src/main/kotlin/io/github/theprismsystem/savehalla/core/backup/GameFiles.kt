package io.github.theprismsystem.savehalla.core.backup

/** The save IDs and title IDs of every disc of [target]. Shorter ones could be part of another name. */
internal fun idsOf(target: GameTarget): List<String> =
    (listOf(target.game) + target.otherDiscs)
        .mapNotNull { it.identity }
        .flatMap { listOf(it.saveId, it.titleId) }
        .filter { it.length >= MIN_ID }
        .distinct()

/** Whether the file at [path] is the game's alone. A card or shared volume can hold other games' saves too. */
internal fun isOnlyOf(
    target: GameTarget,
    path: String,
): Boolean = isNamedFor(target, path) && !SaveLocator.isCard(path)

/** Whether the path itself names the game, by its save ID, title ID or 3DS extdata ID. */
internal fun isNamedFor(
    target: GameTarget,
    path: String,
): Boolean =
    idsOf(target).any { SwitchFolders.ownerPart(path).contains(it, ignoreCase = true) } ||
        (target.game.platform == "3ds" && extdataOf(target).any { path.contains(it, ignoreCase = true) })

/**
 * The folders of a 3DS game's extra data. A game's extdata ID is the low half of its title ID
 * without the last two digits.
 */
private fun extdataOf(target: GameTarget): List<String> =
    (listOf(target.game) + target.otherDiscs)
        .mapNotNull { it.identity?.titleId }
        .filter(TITLE_3DS::matches)
        .map { "/extdata/00000000/00${it.substring(TITLE_LOW, TITLE_LOW + EXTDATA_DIGITS)}/" }

private val TITLE_3DS = Regex("[0-9a-fA-F]{16}")
private const val TITLE_LOW = 8
private const val EXTDATA_DIGITS = 6
private const val MIN_ID = 4
