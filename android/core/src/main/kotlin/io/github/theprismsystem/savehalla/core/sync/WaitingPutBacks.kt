package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.forPackage

/** Puts back the saves that a cut-off restore left half written, as the first step of a sync or by itself. */
class WaitingPutBacks(
    private val stores: SyncStores,
    private val definitions: List<EmulatorDefinition>,
) {
    /**
     * Puts back [pkg]'s saves and returns what to tell the player, if anything. This needs no RomM, no sign-in and
     * no emulator that is turned on. Those of an emulator that runs wait until it closes. When a sync follows at once
     * ([syncFollows]), it is the one to tell of a save that went back over newer files.
     */
    suspend fun putBack(
        pkg: String,
        access: SaveRootAccess,
        twoWay: TwoWay,
        syncFollows: Boolean = false,
    ): String? {
        val definition = definitions.forPackage(pkg)?.takeIf { stores.hasPutBack(pkg) }
        val root = definition?.let { stores.rootOfRun(it, pkg, access) } ?: return null
        val redirects = access.redirectsFor(definition, pkg, root)
        access.homesOnMissingCard(definition, pkg, stores.records.read(), redirects)
        val done = putBack(Installed(definition, pkg, root, redirects), access, twoWay)
        return (if (syncFollows) done else done.copy(replaced = stores.putBackOver(pkg))).note()
    }

    /**
     * As above, for the emulator [at] the folders a sync found. Those in [PutBacks.Done.replaced] are noted for
     * [tell], as the run can still stop before the player hears of it.
     */
    internal suspend fun putBack(
        at: Installed,
        access: SaveRootAccess,
        twoWay: TwoWay?,
    ): PutBacks.Done {
        // Not under a running emulator, which would write its own over it.
        val closed = twoWay?.takeIf { stores.hasPutBack(at.pkg) && !it.running(at.pkg) } ?: return PutBacks.Done()
        val games = stores.library.read().games
        val done =
            closed.puller.putBacks.pending(
                at.pkg,
                at.redirects
                    .withGames(at.definition, at.pkg, at.root, games)
                    .over(access, at.root)
                    .overParts(at.definition, at.pkg, at.root),
            )
        if (done.replaced.isNotEmpty()) {
            val over = done.replaced.map { GameKey(at.pkg, it) }
            stores.records.update { it.copy(putBackOver = it.putBackOver + over) }
        }
        return done.copy(replaced = emptyList())
    }

    /** [ran], a run of [pkg], which if it finished also tells once of the saves that went back over newer files. */
    internal fun tell(
        pkg: String,
        ran: SyncResult.Ran,
    ): SyncResult.Ran {
        val note = PutBacks.Done(replaced = stores.putBackOver(pkg)).note()
        if (note == null || ran.outcome !is BackupOutcome.Done) return ran
        stores.records.update { all -> all.copy(putBackOver = all.putBackOver.filter { it.pkg != pkg }.toSet()) }
        return ran.telling(note)
    }
}

private fun SyncStores.putBackOver(pkg: String): List<String> =
    records
        .read()
        .putBackOver
        .filter { it.pkg == pkg }
        .map { it.path }

private fun SyncStores.hasPutBack(pkg: String): Boolean =
    records
        .read()
        .pendingPutBacks.keys
        .any { it.pkg == pkg }
