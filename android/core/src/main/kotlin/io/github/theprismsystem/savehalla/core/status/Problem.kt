package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.data.DataTrouble
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.settings.Settings

/** Something for the player to look at that no game's row tells of. */
sealed interface Problem {
    /** What the last run of [pkg] says is wrong. */
    data class OfEmulator(
        val pkg: String,
        val reason: String,
    ) : Problem

    /** The games in RomM with a save in [pkg] and no file here, by [titles]. */
    data class NoGameFile(
        val pkg: String,
        val titles: List<String>,
    ) : Problem

    data class OfData(
        val trouble: DataTrouble,
    ) : Problem

    /** RomM's list of games is the one of [readAtMs], as it can't be read now for [reason]. */
    data class OldCatalog(
        val readAtMs: Long,
        val reason: String,
    ) : Problem

    /** The sign-in to RomM ends before long. */
    data class SignInEnds(
        val atMs: Long,
    ) : Problem

    /** What the records don't hold: trouble with the data folder, and why RomM's list, [catalogMs] old, isn't newer. */
    data class Around(
        val data: DataTrouble? = null,
        val catalog: RommException? = null,
        val catalogMs: Long = 0,
    )

    companion object {
        /** How old RomM's list can be before a failed read matters to the player. */
        private const val OLD_MS = 24L * 60 * 60 * 1000

        /** All problems at [now], without those of emulators that are off. */
        fun all(
            records: SyncRecords,
            settings: Settings,
            around: Around,
            now: Long,
        ): List<Problem> {
            val failures = StatusModel.emulatorFailures(records, settings.watched).map { OfEmulator(it.key, it.value) }
            val missing = records.withoutFile.filterKeys { it in settings.watched }.map { NoGameFile(it.key, it.value) }
            val signInEnds = settings.signInEndsAtMs?.takeIf { settings.signInEndsSoon(now) }
            return failures + missing +
                listOfNotNull(
                    signInEnds?.let(::SignInEnds),
                    around.data?.let(::OfData),
                    around.oldCatalog(now)?.takeIf { settings.signedIn != null },
                )
        }

        private fun Around.oldCatalog(now: Long): OldCatalog? {
            val isOld = catalogMs > 0 && now - catalogMs > OLD_MS
            return catalog?.takeIf { isOld }?.let { OldCatalog(catalogMs, it.message.orEmpty()) }
        }
    }
}
