package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PackedSaves
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage

/** The save IDs and title IDs of every disc of [target]. Shorter ones could be part of another name. */
internal fun idsOf(target: GameTarget): List<String> =
    (listOf(target.game) + target.otherDiscs)
        .mapNotNull { it.identity }
        .flatMap { listOf(it.saveId, it.titleId) }
        .filter { it.length >= MIN_ID }
        .distinct()

/** Whether one of [owners], the IDs on a card, is this game's. */
internal fun GameTarget.owns(owners: List<String>): Boolean =
    owners.any { owner -> idsOf(this).any { owner.equals(it, ignoreCase = true) } }

/** Whether the file at [path] is the game's alone. A card or shared volume can hold other games' saves too. */
internal fun EmulatorDefinition.isOnlyOf(
    target: GameTarget,
    path: String,
): Boolean = packed?.isOf(target, path) ?: (isNamedFor(target, path) && !SaveLocator.isCard(path))

/** The files of each game, unless the saves are all in the image of a drive among [files]. */
internal fun EmulatorDefinition.packedIn(files: Collection<String>): PackedSaves? =
    packed?.takeUnless { XboxDriveImage.isIn(files) }

/** Whether the file at [path] is one of [target]'s. */
internal fun PackedSaves.isOf(
    target: GameTarget,
    path: String,
): Boolean = target.game.identity?.let { of(it).holds(path) } == true

/** Whether the path itself names the game, by its save ID, title ID or 3DS extdata ID. */
internal fun isNamedFor(
    target: GameTarget,
    path: String,
): Boolean =
    !target.isOfOtherMaker(path) &&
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

/** The files in [snapshot] of each of [targets], by the game's path. */
internal fun PackedSaves.locate(
    targets: List<GameTarget>,
    snapshot: SaveSnapshot,
): Map<String, List<String>> =
    targets.associate { target ->
        target.game.path to snapshot.files.filter { isOf(target, it) }.sorted()
    }
