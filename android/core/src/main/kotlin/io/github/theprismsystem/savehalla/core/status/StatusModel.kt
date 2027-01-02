package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.openCoreQuestions
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.ShareRecords
import kotlinx.serialization.Serializable

/** What the status line and the ongoing notification are built from. */
data class StatusInput(
    val helperRunning: Boolean,
    val signedOut: Boolean,
    /** Names of the games uploading now. */
    val uploading: List<String>,
    /** Syncs waiting for a connection to RomM. */
    val waiting: Int,
    val needsAnswer: Int,
    val anythingUploaded: Boolean,
    /** Games and emulators whose last backup failed. */
    val failing: Int,
    /** Whether the app may read shared storage, where many emulators keep their saves. */
    val filesAccess: Boolean,
    /** Games in RomM whose saves can't be backed up. */
    val leftOut: Int = 0,
    /** Games with a save here whose file is in no folder SaveHalla knows, so no list has them. */
    val withoutFile: Int = 0,
    /** While the first scan of the game folders runs, how many games it has found. */
    val scanned: Int? = null,
    /** Emulators the player should look at, though their last sync finished. */
    val noted: Int = 0,
    /** Names of the emulators whose saves are being compared with RomM now. */
    val checking: List<String> = emptyList(),
)

/** Games that match several RomM games, by the emulator whose last run found them. */
@Serializable
data class PendingAnswers(
    val byEmulator: Map<String, List<String>> = emptyMap(),
) {
    val count: Int get() =
        byEmulator.values
            .flatten()
            .toSet()
            .size

    /** The first of [paths] the player wasn't asked about after [pkg]'s run before. */
    fun firstNew(
        pkg: String,
        paths: List<String>,
    ): String? = paths.firstOrNull { it !in byEmulator[pkg].orEmpty() }

    /** Only the games of the emulators that sync. */
    fun askingFor(watched: Set<String>) = copy(byEmulator = byEmulator.filterKeys { it in watched })

    fun without(path: String) = copy(byEmulator = byEmulator.mapValues { (_, paths) -> paths - path })

    fun emulatorOf(path: String): String? = byEmulator.entries.firstOrNull { path in it.value }?.key
}

sealed interface Summary {
    /** What SaveHalla found a game for is in RomM. The device can have saves that it knows nothing of. */
    data object AllInRomm : Summary

    data class Uploading(
        val games: List<String>,
    ) : Summary

    data class Checking(
        val emulators: List<String>,
    ) : Summary

    data class NeedsAnswer(
        val count: Int,
    ) : Summary

    /** The first scan of the game folders runs, and has found [games] so far. */
    data class Scanning(
        val games: Int,
    ) : Summary

    data class Waiting(
        val count: Int,
    ) : Summary

    data class Failing(
        val count: Int,
    ) : Summary

    /** The syncs work, but [count] emulators have something the player should look at. */
    data class Noted(
        val count: Int,
    ) : Summary

    /** Nothing waits, but the saves of [count] games can't be backed up. */
    data class LeftOut(
        val count: Int,
    ) : Summary

    data object HelperStopped : Summary

    data object NoFilesAccess : Summary

    data object SignedOut : Summary

    data object Empty : Summary
}

/** The one sentence that sums up the sync state. What stops uploads comes first. */
object StatusModel {
    /**
     * What the player has to settle: games that match several RomM games, games whose core nothing tells,
     * saves on a shared card of no known game, and saves that changed on both sides. Also different
     * saves in emulators that are to have the same one, and watched emulators with
     * several profiles where the player hasn't chosen one, or chose one that's gone.
     */
    fun needsAnswer(
        pending: PendingAnswers,
        records: SyncRecords,
        settings: Settings = Settings(),
        shares: ShareRecords = ShareRecords(),
    ): Int =
        shares.openQuestions(settings).size +
            pending.askingFor(settings.watched).count +
            records.conflicts.keys.count { it.game.pkg in settings.watched } +
            records.openCoreQuestions.keys.count { it.pkg in settings.watched } +
            records.unclaimed.count { it.pkg in settings.watched } +
            records.profileChoices.count { (pkg, choices) ->
                pkg in settings.watched && settings.profiles[pkg] !in choices
            }

    /** Games whose last backup failed, and emulators whose last run stopped early. */
    fun failing(
        records: SyncRecords,
        watched: Set<String>,
    ): Int =
        records.games.count { (key, record) -> record.problem != null && key.pkg in watched } +
            records.emulatorErrors.count { (pkg, error) -> pkg in watched && !error.ran }

    /** Emulators whose last run finished with something the player should look at. */
    fun noted(
        records: SyncRecords,
        watched: Set<String>,
    ): Int = records.emulatorErrors.count { (pkg, error) -> pkg in watched && error.ran }

    /** The games whose file the [watched] emulators' last runs looked for in vain, each once. */
    fun withoutFile(
        records: SyncRecords,
        watched: Set<String>,
    ): Int =
        records.withoutFile
            .filterKeys { it in watched }
            .values
            .flatten()
            .distinct()
            .size

    /**
     * The games in the list of Status that aren't backed up, each once. A game with a conflict in an emulator that
     * the player turned off says so on its row only.
     */
    fun leftOut(rows: List<StatusRow>): Int =
        rows
            .filter { it.kind.notBackedUp && it.reason != NotBackedUp.EMULATOR_OFF }
            .distinctBy { it.path }
            .size

    /** What each watched emulator's last run says is wrong, by package. */
    fun emulatorFailures(
        records: SyncRecords,
        watched: Set<String>,
    ): Map<String, String> = records.emulatorErrors.filterKeys { it in watched }.mapValues { it.value.message }

    fun summary(input: StatusInput): Summary =
        when {
            input.signedOut -> Summary.SignedOut
            !input.helperRunning -> Summary.HelperStopped
            !input.filesAccess -> Summary.NoFilesAccess
            input.needsAnswer > 0 -> Summary.NeedsAnswer(input.needsAnswer)
            input.failing > 0 -> Summary.Failing(input.failing)
            input.scanned != null -> Summary.Scanning(input.scanned)
            input.uploading.isNotEmpty() -> Summary.Uploading(input.uploading)
            input.checking.isNotEmpty() -> Summary.Checking(input.checking)
            input.waiting > 0 -> Summary.Waiting(input.waiting)
            input.noted > 0 -> Summary.Noted(input.noted)
            input.leftOut + input.withoutFile > 0 -> Summary.LeftOut(input.leftOut + input.withoutFile)
            input.anythingUploaded -> Summary.AllInRomm
            else -> Summary.Empty
        }
}
