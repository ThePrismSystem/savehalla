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

/**
 * Sends RomM the games it lacks, when the player asks for it: each game no RomM game matches, on a
 * platform RomM has, that the player didn't say RomM lacks. A disc's tracks follow once RomM has made
 * a game of its cue sheet. RomM then scans those platforms, so the games turn up in its library.
 */
class GameUploader(
    private val uploads: GameUploads,
    private val records: JsonFileStore<UploadRecords>,
    private val catalog: suspend () -> RommCatalog,
    private val answers: () -> MatchAnswers,
    private val ensureHashes: (LocalGame) -> LocalGame,
    private val uploading: (String?) -> Unit,
) {
    /** Sends what RomM lacks; a run that starts while another is under way leaves it to that one. */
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
        sendTracks(current, platforms)
        val noPlatform = HashMap<String, String>()
        val sent = mutableListOf<Pair<String, Int>>()
        for (game in lacking(games, current)) {
            val platform = platforms.firstOrNull { PlatformSlugs.same(it.slug, game.platform.orEmpty()) }
            val files = DiscFiles.of(File(game.path))
            when {
                platform == null -> noPlatform[game.path] = game.platform.orEmpty()
                files != null && send(game, platform.id, files) -> sent += game.path to platform.id
            }
        }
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
            )
        }
        val tracksWaiting =
            records
                .read()
                .games.values
                .any { it.rest.isNotEmpty() }
        return UploadSummary(paths.toList(), (scanned && paths.isNotEmpty()) || tracksWaiting)
    }

    /** Whether RomM started a scan of [platformIds]; one it refuses or can't run leaves the games to its own scan. */
    private suspend fun scan(platformIds: List<Int>): Boolean =
        try {
            uploads.scan(platformIds)
        } catch (_: RommException) {
            false
        }

    private fun lacking(
        games: List<LocalGame>,
        current: RommCatalog,
    ): List<LocalGame> {
        val given = answers()
        val sent = records.read().games
        val matcher = Matcher(ensureHashes)
        return games.filter { game ->
            !game.isFolder &&
                game.installedBy == null &&
                game.platform != null &&
                game.path !in given.byPath &&
                sent[game.path]?.let { it.size == game.size && it.mtimeMs == game.mtimeMs } != true &&
                matcher.match(game, current, given) == MatchResult.NotInRomm
        }
    }

    /** Sends a game's first file and notes the rest; false when RomM didn't take it. */
    private suspend fun send(
        game: LocalGame,
        platformId: Int,
        files: List<File>,
    ): Boolean {
        val first = files.first()
        if (!first.isFile) return false
        val taken = upload(game.path, GameUpload(platformId, first))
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
    ) {
        val slugs = platforms.associate { it.id to it.slug }
        for ((path, record) in records.read().games) {
            val rom =
                slugs[record.platformId]?.let { slug ->
                    current.onPlatform(slug).firstOrNull {
                        it.fsName ==
                            record.fileName
                    }
                }
            if (rom != null) {
                val folder = File(path).parentFile
                val left =
                    record.rest.dropWhile {
                        upload(
                            path,
                            GameUpload(record.platformId, File(folder, it), romId = rom.id),
                        )
                    }
                records.update { all ->
                    all.copy(
                        games =
                            all.games + (path to record.copy(rest = left, waitingForScan = false)),
                    )
                }
            }
        }
    }

    private suspend fun upload(
        path: String,
        upload: GameUpload,
    ): Boolean {
        uploading(path)
        return try {
            uploads.uploadGame(upload) {}
            true
        } catch (_: RommException) {
            // Tried again on the next run.
            false
        } catch (_: IOException) {
            // A file that can't be read now is tried again on the next run.
            false
        } finally {
            uploading(null)
        }
    }

    private companion object {
        /** Runs started together, such as the twice-daily one and one asked for, would send the same games. */
        val oneRun = Mutex()
    }
}
