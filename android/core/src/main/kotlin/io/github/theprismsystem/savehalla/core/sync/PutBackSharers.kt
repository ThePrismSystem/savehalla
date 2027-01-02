package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.PutBackEnd
import io.github.theprismsystem.savehalla.core.backup.PutBackNews
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.foldersOf

/**
 * The other emulators that save in a folder of [key]'s, or in one that holds one of [files]: the same save can be
 * theirs too.
 */
internal fun SyncRecords.sharersOf(
    key: GameKey,
    files: Set<String>,
): Set<String> {
    val own = foldersOf(key.pkg).map(DocumentTree::real)
    val packages = saveRoots.keys + groupFolders.keys - key.pkg
    return packages
        .filter { pkg ->
            foldersOf(pkg).map(DocumentTree::real).any { folder ->
                folder in own || files.any { it.startsWith("$folder/") }
            }
        }.toSet()
}

/**
 * These records without the save that [packages] last synced of the game at [path]. An equal one in RomM is then noted
 * again, and the player is asked about another one.
 */
internal fun SyncRecords.comparingAnew(
    path: String,
    packages: Set<String>,
): SyncRecords =
    if (packages.isEmpty()) {
        this
    } else {
        copy(
            games =
                games.mapValues { (at, game) ->
                    val isShared = at.path == path && at.pkg in packages
                    if (isShared) game.copy(contentHash = null, pulledSaveId = null) else game
                },
        )
    }

/** These records with [why] the copy for the game under [key] couldn't go back, or without a reason. */
internal fun SyncRecords.withPutBackTrouble(
    key: GameKey,
    why: String?,
): SyncRecords = copy(putBackTrouble = putBackTrouble - key + listOfNotNull(why?.let { key to it }))

/**
 * These records once the emulator of [key] is gone from the device, and nothing tells where the files of its [copy]
 * were. The files stay as they are, and those who share them ask about the save and hear why. So does the emulator if
 * it comes back, as an app that Android archived.
 */
internal fun SyncRecords.withEmulatorGone(
    key: GameKey,
    copy: KeptCopy,
): SyncRecords {
    val sharers = sharersOf(key, copy.realFiles()) + key.pkg
    val news = sharers.associate { GameKey(it, key.path) to PutBackNews(PutBackEnd.EMULATOR_GONE) }
    return withoutPutBack(key).comparingAnew(key.path, sharers).let { it.copy(putBackNews = it.putBackNews + news) }
}
