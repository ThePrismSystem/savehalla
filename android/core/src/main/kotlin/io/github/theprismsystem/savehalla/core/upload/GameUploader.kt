package io.github.theprismsystem.savehalla.core.upload

import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommPlatform
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.sync.Mutex
import java.io.File
import java.io.IOException

/** The games a run sent, and whether a run soon after should read RomM's games again. */
data class UploadSummary(
    val uploaded: List<String>,
    val followUp: Boolean,
)

/** Reads a game's ID and its hashes from its file, where they aren't known yet. */
class GameReads(
    val identify: (LocalGame) -> LocalGame,
    val ensureHashes: (LocalGame) -> LocalGame,
)

/**
 * Sends RomM the games it lacks, when the player asks for it. That is each game no RomM game
 * matches, on a platform RomM has, that the player didn't say RomM lacks.
 *
 * A disc's tracks follow once RomM has made a game of its cue sheet. RomM then scans those
 * platforms, so the games turn up in its library.
 *
 * A game that can't be sent is noted with the reason. RomM refusing the sign-in stops the run. A
 * game whose upload was cut short goes after the others next time, so one that never gets through
 * doesn't hold them up.
 */
class GameUploader(
    private val uploads: GameUploads,
    private val records: JsonFileStore<UploadRecords>,
    private val catalog: suspend () -> RommCatalog,
    private val answers: () -> MatchAnswers,
    private val reads: GameReads,
    private val uploading: (String?) -> Unit,
) {
    /** Sends what RomM lacks. A run that starts while another is under way leaves it to that one. */
    suspend fun run(games: List<LocalGame>): UploadSummary {
        if (!oneRun.tryLock()) return UploadSummary(emptyList(), followUp = false)
        try {
            return sendAll(games)
        } finally {
            oneRun.unlock()
        }
    }

    private suspend fun sendAll(games: List<LocalGame>): UploadSummary {
        val platforms = uploads.platforms()
        val current = catalog()
        val stopped = records.read().stopped
        sendTracks(current, platforms) { it !in stopped }
        val noPlatform = HashMap<String, String>()
        val playlists = mutableSetOf<String>()
        val sent = mutableListOf<Pair<String, Int>>()
        for (game in lacking(games, current, stopped)) {
            val platform = platformOf(game, platforms)
            if (DiscFiles.isPlaylist(File(game.path))) {
                playlists += game.path
            } else if (platform == null) {
                noPlatform[game.path] = game.platform.orEmpty()
            } else if (filesOf(game)?.let { send(game, platform.id, it) } == true) {
                sent += game.path to platform.id
            }
        }
        sendTracks(current, platforms) { it in stopped }
        val scanned = sent.isEmpty() || scan(sent.map { it.second }.distinct())
        val paths = sent.map { it.first }.toSet()
        records.update { all ->
            all.copy(
                games =
                    all.games.mapValues { (path, record) ->
                        if (path in
                            paths
                        ) {
                            record.copy(waitingForScan = !scanned)
                        } else {
                            record
                        }
                    },
                noPlatform = noPlatform,
                playlists = playlists,
            )
        }
        val tracksWaiting =
            records
                .read()
                .games.values
                .any { it.rest.isNotEmpty() && it.stalled < MAX_STALLED }
        return UploadSummary(paths.toList(), (scanned && paths.isNotEmpty()) || tracksWaiting)
    }

    /** The files of [game], or null with a note of why it can't go. */
    private fun filesOf(game: LocalGame): List<File>? {
        val file = File(game.path)
        return try {
            DiscFiles.of(file).also {
                // A sheet needs every track it names.
                if (it == null) note(game.path, file, MISSING_TRACK, true)
            }
        } catch (_: IOException) {
            note(game.path, file, UNREAD_SHEET, true)
            null
        }
    }

    /** Whether RomM started a scan of [platformIds]. One it refuses or can't run leaves the games to its own scan. */
    private suspend fun scan(platformIds: List<Int>): Boolean =
        try {
            uploads.scan(platformIds)
        } catch (_: RommException) {
            false
        }

    /** Each game RomM lacks as soon as that's known, so a small one doesn't wait for a large one to be hashed. */
    private fun lacking(
        games: List<LocalGame>,
        current: RommCatalog,
        stopped: Set<String>,
    ): Sequence<LocalGame> {
        val given = answers()
        val known = records.read()
        val sent = known.games
        // A name alone can be another file's, and the wrong answer here sends a game RomM has a second time.
        val matcher = Matcher(thorough = true, ensureHashes = reads.ensureHashes)
        val inOrder = games.sortedWith(compareBy({ it.path in stopped }, { it.size }))
        return inOrder.asSequence().map(reads.identify).filter { game ->
            // An update or DLC is no game, which a file no sync has opened can still turn out to be.
            game.identity?.isAddOn != true &&
                !game.isFolder &&
                game.installedBy == null &&
                game.platform != null &&
                game.path !in given.byPath &&
                known.failed[game.path]?.stands(File(game.path)) != true &&
                sent[game.path]?.let { it.size == game.size && it.mtimeMs == game.mtimeMs } != true &&
                matcher.match(game, current, given) == MatchResult.NotInRomm
        }
    }

    /** Sends a game's first file and notes the rest. False when RomM didn't take it. */
    private suspend fun send(
        game: LocalGame,
        platformId: Int,
        files: List<File>,
    ): Boolean {
        val first = files.first()
        val before = records.read()
        val mayBeThere =
            game.path in before.stopped ||
                before.failed[game.path]?.let { it.mayBeThere && it.fileName == first.name } == true
        val taken = upload(game.path, GameUpload(platformId, first), mayBeThere)
        if (taken) {
            val record = UploadRecord(game.size, game.mtimeMs, platformId, first.name, files.drop(1).map { it.name })
            records.update { it.copy(games = it.games + (game.path to record)) }
        }
        return taken
    }

    /** Sends the tracks of discs whose cue sheet RomM has made a game of by now. */
    private suspend fun sendTracks(
        current: RommCatalog,
        platforms: List<RommPlatform>,
        which: (path: String) -> Boolean,
    ) {
        val slugs = platforms.associate { it.id to it.slug }
        val known = records.read()
        for ((path, record) in known.games.filterKeys(which)) {
            val rom = slugs[record.platformId]?.let { known.gameOf(record, current.onPlatform(it)) }
            if (rom == null) {
                if (record.rest.isNotEmpty()) change(path) { it.copy(stalled = it.stalled + 1) }
            } else {
                // Noted before the first track goes: from then on RomM has the game under another name.
                change(path) { it.copy(romId = rom.id) }
                val folder = File(path).parentFile
                val left =
                    record.rest.dropWhile {
                        val track = File(folder, it)
                        known.failed[path]?.stands(track) != true &&
                            upload(path, GameUpload(record.platformId, track, romId = rom.id), mayBeThere = true)
                    }
                val stalled = if (left.isEmpty() || left.size < record.rest.size) 0 else record.stalled + 1
                change(path) { it.copy(rest = left, waitingForScan = false, stalled = stalled) }
            }
        }
    }

    private fun change(
        path: String,
        to: (UploadRecord) -> UploadRecord,
    ) = records.update { all -> all.copy(games = all.games + (path to to(all.games.getValue(path)))) }

    private suspend fun upload(
        path: String,
        upload: GameUpload,
        mayBeThere: Boolean,
    ): Boolean {
        // Sent anyway, a file that's gone would arrive empty.
        if (!upload.file.isFile) return note(path, upload.file, "${upload.file.name} is gone", again = true)
        uploading(path)
        records.update { it.copy(stopped = it.stopped + path) }
        return try {
            if (uploads.uploadGame(upload) {} || mayBeThere) {
                records.update { it.copy(failed = it.failed - path, stopped = it.stopped - path) }
                true
            } else {
                note(path, upload.file, OTHER_FILE, again = true)
            }
        } catch (e: RommException.Unauthorized) {
            throw e
        } catch (e: RommException.Blocked) {
            note(path, upload.file, e.message.orEmpty(), again = true)
        } catch (e: RommException) {
            note(path, upload.file, e.message.orEmpty(), e.retryable, mayBeThere = e.retryable)
        } catch (_: IOException) {
            note(path, upload.file, "SaveHalla couldn't read ${upload.file.name}", again = true)
        } finally {
            uploading(null)
        }
    }

    /** Keeps why the game at [path] didn't go up. Returns false, as it didn't. */
    private fun note(
        path: String,
        file: File,
        reason: String,
        again: Boolean,
        mayBeThere: Boolean = false,
    ): Boolean {
        val failure = UploadFailure(reason, file.name, file.length(), file.lastModified(), again, mayBeThere)
        records.update { it.copy(failed = it.failed + (path to failure), stopped = it.stopped - path) }
        return false
    }

    private companion object {
        /** Runs started together, such as the twice-daily one and one asked for, would send the same games. */
        val oneRun = Mutex()
        const val OTHER_FILE = "RomM has another file with this name"

        /** Runs without a track sent before the games wait for the next ordinary run. */
        const val MAX_STALLED = 4
        const val MISSING_TRACK = "A track its disc sheet names is missing"
        const val UNREAD_SHEET = "Its disc sheet can't be read"
    }
}

/** RomM's platform for [game]. One for a part of its system, such as the DSi, only when there is no other. */
private fun platformOf(
    game: LocalGame,
    platforms: List<RommPlatform>,
): RommPlatform? =
    platforms
        .filter { PlatformSlugs.same(it.slug, game.platform.orEmpty()) }
        .minByOrNull { PlatformSlugs.isOffshoot(it.slug) }
