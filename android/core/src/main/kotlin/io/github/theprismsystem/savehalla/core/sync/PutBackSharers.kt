package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.PutBackEnd
import io.github.theprismsystem.savehalla.core.backup.PutBackNews
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.foldersOf
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
import java.io.IOException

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

/** The files that the restore of a copy, or the copy itself, wrote: by path below the save root, and by real path. */
internal class TouchedFiles(
    private val names: Set<String>,
    private val files: Set<String>,
) {
    /** Whether [record]'s file [name], below one of [folders], is one of them. A setting can move it to a folder. */
    fun has(
        name: String,
        record: GameRecord,
        folders: Set<String>,
    ): Boolean =
        name in names ||
            (folders + record.saveFolders).any { folder ->
                listOf(name, name.substringAfterLast('/')).any { DocumentTree.real("$folder/$it") in files }
            }
}

/** The files of [copy], of the game under [key]. Once the copy is gone, what that game last had counts. */
private fun SyncRecords.touchedBy(
    key: GameKey,
    copy: KeptCopy,
): TouchedFiles {
    val made =
        try {
            copy.manifest()
        } catch (_: IOException) {
            null
        }
    val paths = made?.paths.orEmpty() + copy.added().map { it.removePrefix("${made?.root}/") }
    val own = games[key]?.takeIf { made == null }?.let { it.snapshot.keys - it.states.keys }.orEmpty()
    // Of an Xbox drive, only the one game's part is written.
    return TouchedFiles(
        (paths + own).toSet() - XboxDriveImage.FILE,
        copy.realFiles().filterNot { it.endsWith("/${XboxDriveImage.FILE}") }.toSet(),
    )
}

/**
 * These records without the save that the other games with a file of [copy] last synced, here and in the emulators that
 * share its folder. A memory card has the saves of many games, and all went back with it. An equal save in RomM is then
 * noted again, and the player is asked about another one. With [andOwn], that goes for the game under [key] too.
 */
internal fun SyncRecords.comparingAnew(
    key: GameKey,
    copy: KeptCopy,
    andOwn: Boolean,
): SyncRecords {
    val touched = touchedBy(key, copy)
    val packages = sharersOf(key, copy.realFiles()) + key.pkg
    return copy(
        games =
            games.mapValues { (at, game) ->
                val hit = { name: String -> touched.has(name, game, foldersOf(at.pkg)) }
                val isMistaken = at.pkg in packages && (at.path == key.path || game.snapshot.keys.any(hit))
                when {
                    at == key && !andOwn -> game
                    isMistaken ->
                        game.copy(
                            contentHash = null,
                            pulledSaveId = null,
                            syncedRow = null,
                            states = game.states.filterKeys { !hit(it) },
                        )
                    else -> game
                }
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
    return comparingAnew(key, copy, andOwn = true).withoutPutBack(key).let {
        it.copy(putBackNews = it.putBackNews + news)
    }
}
