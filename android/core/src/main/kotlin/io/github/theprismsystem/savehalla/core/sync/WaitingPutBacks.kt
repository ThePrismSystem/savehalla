package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.PutBackEnd
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import java.io.File
import java.io.IOException

/** Puts back the saves that a cut-off restore left half written, as the first step of a sync or by itself. */
class WaitingPutBacks(
    private val stores: SyncStores,
    private val definitions: List<EmulatorDefinition>,
) {
    /**
     * Puts back [pkg]'s saves and returns what to tell the player, if anything. This needs no RomM, no sign-in and
     * no emulator that is turned on. Those of an emulator that runs wait until it closes. When a sync follows at once
     * ([syncFollows]), it is the one to tell what became of them, and which still wait. [isRemoved]
     * says that the emulator isn't on the device any more.
     */
    suspend fun putBack(
        pkg: String,
        access: SaveRootAccess,
        twoWay: TwoWay,
        syncFollows: Boolean = false,
        isRemoved: Boolean = false,
    ): String? {
        val definition = definitions.forPackage(pkg)?.takeIf { stores.hasPutBack(pkg) }
        val root =
            try {
                definition?.let { stores.rootOfRun(it, pkg, access) }
            } catch (e: HelperUnavailable) {
                throw e
            } catch (e: IOException) {
                putBackInPlace(pkg, access, twoWay, isRemoved, e.message)
                throw e
            }
        if (definition == null || root == null) {
            putBackInPlace(pkg, access, twoWay, isRemoved)
            return null
        }
        val redirects = access.redirectsFor(definition, pkg, root)
        access.homesOnMissingCard(definition, pkg, stores.records.read(), redirects)
        val done = putBack(Installed(definition, pkg, root, redirects), access, twoWay)
        // The note of an earlier try says that the save isn't back yet.
        if (!stores.hasPutBack(pkg)) {
            stores.records.update { all ->
                val isNote = all.emulatorErrors[pkg]?.message?.contains(STILL_WAITS) == true
                if (isNote) all.copy(emulatorErrors = all.emulatorErrors - pkg) else all
            }
        }
        val notes = if (syncFollows) emptyList() else listOfNotNull(stores.news(pkg).note(), done.note())
        return notes.joinToString(" ").ifEmpty { null }
    }

    /**
     * Puts back [pkg]'s saves though its save folder can't be found, as after the player removed it. Another emulator
     * can save in the same files, and doesn't sync them until they are whole. What becomes of these copies is noted
     * for when the emulator syncs again. Where the files of a copy of an earlier version were isn't known. Such a copy
     * waits for the emulator, with [why] its folder can't be found. It waits no longer once the emulator [isRemoved],
     * unless the SD card with its files is out.
     */
    private suspend fun putBackInPlace(
        pkg: String,
        access: SaveRootAccess,
        twoWay: TwoWay,
        isRemoved: Boolean,
        why: String? = null,
    ) {
        if (!stores.hasPutBack(pkg) || twoWay.running(pkg)) return
        val putBacks = twoWay.puller.putBacks
        putBacks.pending(pkg) { it.inPlace(access) }
        val left =
            stores.records
                .read()
                .pendingPutBacks
                .filterKeys { it.pkg == pkg }
                .mapValues { KeptCopy(File(it.value)) }
        left.filterValues { it.inPlace(access) == null }.forEach { (key, kept) ->
            val isGone = isRemoved && !isOnMissingCard(kept, kept.whole(), access)
            if (isGone) putBacks.ages.forget(kept.folder.name)
            stores.records.update {
                if (isGone) it.withEmulatorGone(key, kept) else it.withPutBackTrouble(key, why ?: NO_FOLDER)
            }
        }
    }

    /**
     * As above, for the emulator [at] the folders a sync found. This returns only those that still wait. What became
     * of the others is noted for [tell], as the run can still stop before the player hears of it.
     */
    internal suspend fun putBack(
        at: Installed,
        access: SaveRootAccess,
        twoWay: TwoWay?,
    ): PutBacks.Done {
        // Not under a running emulator, which would write its own over it.
        val closed = twoWay?.takeIf { stores.hasPutBack(at.pkg) && !it.running(at.pkg) } ?: return PutBacks.Done()
        val done = closed.puller.putBacks.pending(at.pkg, at.reachAll(stores, access))
        return PutBacks.Done(waiting = done.waiting)
    }

    /** [ran], a run of [pkg], which if it finished also tells once what became of the copies. */
    internal fun tell(
        pkg: String,
        ran: SyncResult.Ran,
    ): SyncResult.Ran {
        val states =
            stores.records
                .read()
                .movedStates
                .filter { it.pkg == pkg }
                .toSet()
        val notes = listOfNotNull(stores.news(pkg).note(), states.movedStatesNote())
        if (notes.isEmpty() || ran.outcome !is BackupOutcome.Done) return ran
        stores.records.update { all ->
            all.copy(putBackNews = all.putBackNews.filterKeys { it.pkg != pkg }, movedStates = all.movedStates - states)
        }
        return ran.telling(notes.joinToString(" "))
    }
}

private const val NO_FOLDER = "SaveHalla can't find the save folder of that emulator"

/** What became of [pkg]'s copies that no finished run has told of. */
private fun SyncStores.news(pkg: String): PutBacks.Done {
    val news =
        records
            .read()
            .putBackNews
            .filterKeys { it.pkg == pkg }
            .mapKeys { it.key.path }

    fun those(end: PutBackEnd) = news.filterValues { it.end == end }.keys.toList()
    return PutBacks.Done(
        lost = those(PutBackEnd.LOST),
        replaced = those(PutBackEnd.REPLACED),
        mixed = those(PutBackEnd.MIXED),
        onDrive = those(PutBackEnd.ON_DRIVE),
        playedOn = those(PutBackEnd.PLAYED_ON),
        cardGone = those(PutBackEnd.CARD_GONE),
        emulatorGone = those(PutBackEnd.EMULATOR_GONE),
        cards = news.values.flatMap { it.cards }.toSet(),
    )
}

private fun SyncStores.hasPutBack(pkg: String): Boolean =
    records
        .read()
        .pendingPutBacks.keys
        .any { it.pkg == pkg }
