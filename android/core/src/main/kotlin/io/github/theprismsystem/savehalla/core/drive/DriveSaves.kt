package io.github.theprismsystem.savehalla.core.drive

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.UnreadableCard
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipFile

/**
 * The saves of X1 BOX, which has the Xbox's drive in an image, or as folders while the player gave it no image. Both
 * give the same units, so what was last synced is known by a unit's hash in both.
 */
object XboxDriveImage {
    const val LAYOUT = "x1box"

    /** The name that X1 BOX gives the image, in the save root. Sigil expects the same one. */
    const val FILE = "hdd.img"

    internal fun isIn(listing: Collection<String>) = FILE in listing

    /** The game with the title ID [id], which is all that the drive has of it. */
    internal fun gameOf(id: String) = GameIdentity("xbox", id, id, id, 0)

    /** The game that the safety copy [unit] is of. Null for an empty one, of a game that had no save. */
    internal fun gameIn(unit: File): GameIdentity? {
        if (unit.length() == 0L) return null
        val id =
            ZipFile(unit).use { zip ->
                zip
                    .entries()
                    .nextElement()
                    .name
                    .split('/')[1]
                    .uppercase()
            }
        return gameOf(id)
    }
}

/**
 * This request as sigil gets it for the image. It sees no other file: an eeprom.bin that it can't open would stop
 * the sync, and the saves go as they are, without a new signature for another console.
 */
private fun CollectRequest.onImage(state: ByteArray?) = copy(listing = listOf(XboxDriveImage.FILE), state = state)

/** Collects from the image with [image], and from folders with [folders]. [read] opens the image at a path. */
class DriveCollector(
    private val image: SaveCollector,
    private val folders: SaveCollector,
    private val read: (path: String) -> ReadAt,
) : SaveCollector {
    override fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult =
        if (XboxDriveImage.isIn(request.listing)) {
            // Any other state is sigil's own, of a restore that stopped. It knows from that what was left half written.
            val unfinished = request.state?.takeUnless { HASH.matches(it.decodeToString()) }
            val result = image.collect(request.onImage(unfinished), into)
            when {
                result !is CollectResult.Collected || result.change == SaveChange.RESTORE_UNDONE -> result
                else -> result.since(request.state)
            }
        } else {
            folders.collect(request, into)
        }

    /** This result with the unit's hash as what was last synced, and whether it is another one than [state]. */
    private fun CollectResult.Collected.since(state: ByteArray?): CollectResult.Collected {
        val change = if (contentHash == state?.decodeToString()) SaveChange.UNCHANGED else SaveChange.CHANGED
        return CollectResult.Collected(artifact, contentHash, change, contentHash.encodeToByteArray(), unowned)
    }

    override fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): List<String> =
        try {
            read(cardPath).use { XboxDrive(DiskImage.of(it)).gameIds() }
        } catch (e: DamagedDrive) {
            throw UnreadableCard(e.message.orEmpty()).apply { initCause(e) }
        }

    override fun subdirs(layout: String): List<String> = folders.subdirs(layout)

    private companion object {
        val HASH = Regex("[0-9a-f]{32}")
    }
}

/** Restores to the image with [image], and to folders with [folders]. [collector] tells what the image has now. */
class DriveRestorer(
    private val image: SaveRestorer,
    private val folders: SaveRestorer,
    private val collector: SaveCollector,
) : SaveRestorer {
    override fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult {
        if (!XboxDriveImage.isIn(request.collect.listing)) return folders.restore(request, unit)
        val incoming = File(unit.path + ".now")
        return try {
            val now = if (request.overwriteLocal) null else collector.collect(request.collect, incoming)
            when {
                now is CollectResult.Refused -> RestoreResult.Refused(now.why)
                now is CollectResult.Collected && now.change == SaveChange.CHANGED -> RestoreResult.Conflict
                else -> restored(request, unit, incoming)
            }
        } finally {
            incoming.delete()
        }
    }

    private fun restored(
        request: RestoreRequest,
        unit: File,
        temp: File,
    ): RestoreResult {
        val collect = request.collect.onImage(state = null)
        val result = image.restore(request.copy(collect = collect, overwriteLocal = true), unit)
        if (result !is RestoreResult.Restored) return result
        return when (val now = collector.collect(collect, temp)) {
            is CollectResult.Collected -> RestoreResult.Restored(now.state)
            is CollectResult.Refused -> RestoreResult.Refused(now.why)
            is CollectResult.NoSaves -> RestoreResult.Restored(ByteArray(0))
        }
    }
}

/**
 * Reads and writes one game's saves on the image as if they were the image. So a safety copy before a restore is that
 * game's unit, in place of a drive of 8 GB, and putting it back changes nothing of the other games.
 */
class DriveSaves(
    private val collector: SaveCollector,
    private val restorer: SaveRestorer,
) {
    fun over(
        access: SaveRootAccess,
        root: String,
        game: GameIdentity,
    ): SaveRootAccess = OneGame(access, root, game)

    private inner class OneGame(
        private val inner: SaveRootAccess,
        private val root: String,
        game: GameIdentity,
    ) : SaveRootAccess by inner {
        private val request =
            CollectRequest(
                game,
                XboxDriveImage.LAYOUT,
                "",
                root,
                listOf(XboxDriveImage.FILE),
                emptyMap(),
                null,
                null,
            )

        private fun isImage(path: String) = path == "$root/${XboxDriveImage.FILE}"

        /** An empty file stands for a game without saves. */
        override suspend fun copy(
            path: String,
            into: File,
        ) {
            if (!isImage(path)) return inner.copy(path, into)
            when (val result = collector.collect(request, into)) {
                is CollectResult.Collected -> Unit
                is CollectResult.NoSaves -> into.writeBytes(ByteArray(0))
                is CollectResult.Refused -> throw IOException(result.why.message)
            }
        }

        override suspend fun sha256(path: String): String {
            if (!isImage(path)) return inner.sha256(path)
            val unit = Files.createTempFile("drive", ".zip").toFile()
            return try {
                when (val result = collector.collect(request, unit)) {
                    is CollectResult.Collected -> result.contentHash
                    is CollectResult.NoSaves -> ""
                    is CollectResult.Refused -> throw IOException(result.why.message)
                }
            } finally {
                unit.delete()
            }
        }

        /** Sigil can't take a game's saves off a drive, so an empty file goes back only when there are none. */
        override suspend fun write(
            path: String,
            from: File,
        ) {
            if (!isImage(path)) return inner.write(path, from)
            if (from.length() == 0L) {
                if (sha256(path).isNotEmpty()) throw IOException("SaveHalla can't remove a save from the Xbox drive")
                return
            }
            val result = restorer.restore(RestoreRequest(request, overwriteLocal = true), from)
            if (result !is RestoreResult.Restored) throw IOException("The drive didn't take the save back")
        }

        /** The image has the saves of every game, so no restore of one may remove it. */
        override suspend fun remove(path: String) {
            if (isImage(path)) throw IOException("The drive has saves of other games")
            inner.remove(path)
        }
    }
}
