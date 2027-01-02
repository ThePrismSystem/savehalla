package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.store.forceNames
import io.github.theprismsystem.savehalla.core.store.forceToStorage
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * Which safety copies are SaveHalla's own work, by the hash of their manifest. Kept private, as other apps can
 * write in the player's folder.
 */
@Serializable
data class CopyTrust(
    /** Those moved to the player's folder. Any other there is from before a reset, or was changed. */
    val shared: Set<String> = emptySet(),
    /** Those moved in from there that weren't known. */
    val doubtful: Set<String> = emptySet(),
    /** Those moved in from there that SaveHalla made, but without the hashes that show a change since. */
    val unsealed: Set<String> = emptySet(),
)

/** The safety copies in the player's [dir], when there is one that can be opened, and their way there and back. */
class SharedCopies(
    private val folder: () -> File?,
    private val trust: JsonFileStore<CopyTrust>,
) {
    val dir: File? get() = folder()

    /**
     * Whether [copy] is as SaveHalla made it. [isShared] says that it's in [dir]. Another app could have changed a
     * file there that has no hash in the manifest, as in the copies of the first versions.
     */
    internal fun trusts(
        copy: KeptCopy,
        isShared: Boolean,
    ): Boolean =
        if (isShared) {
            made(copy, isShared = true) && copy.whole()?.isSealed == true
        } else {
            asked(copy) { it !in doubtful && it !in unsealed }
        }

    /** Whether SaveHalla made [copy], whatever its files hold now. */
    internal fun made(
        copy: KeptCopy,
        isShared: Boolean,
    ): Boolean = asked(copy) { if (isShared) it in shared else it !in doubtful }

    /** What [answer] says of the hash of [copy]'s manifest. No for one that just went. */
    private fun asked(
        copy: KeptCopy,
        answer: CopyTrust.(seal: String) -> Boolean,
    ): Boolean =
        try {
            trust.read().answer(copy.seal())
        } catch (_: IOException) {
            false
        }

    /**
     * Moves the finished copies in [from] here, apart from those in [pending]. Whether some were too new
     * [now], as the restore they are for may still note itself. Throws when they can't be written.
     */
    internal fun moveOut(
        from: File,
        pending: Set<String>,
        now: Long,
    ): Boolean {
        val to = dir ?: return false
        val done =
            folders(from).map { it.first }.filter { folder ->
                folder.path !in pending && KeptCopy(folder).whole()?.origins?.isNotEmpty() == true
            }
        val (old, new) = done.partition { now - KeptCopy(it).madeAtMs >= SafetyCopies.SETTLED_MS }
        old.forEach { folder ->
            // Of the private copy: another app can change the one in the player's folder at any time.
            val copy = KeptCopy(folder)
            val isMade = made(copy, isShared = false)
            if (trusts(copy, isShared = false)) copy.sealAll()
            val seal = copy.seal()
            move(folder, to, seal) { if (isMade) trust.update { it.copy(shared = it.shared + seal) } }
        }
        return new.isNotEmpty()
    }

    /** Moves the copies in [from], a folder the player no longer uses, to the private [to]. */
    internal fun moveIn(
        from: File,
        to: File,
    ) {
        folders(from).map { it.first }.filter { KeptCopy(it).whole(read = true) != null }.forEach { folder ->
            move(folder, to) { arrived ->
                // Asked of the private copy, for the same reason.
                if (!made(arrived, isShared = true)) {
                    trust.update { it.copy(doubtful = it.doubtful + arrived.seal()) }
                } else if (!trusts(arrived, isShared = true)) {
                    trust.update { it.copy(unsealed = it.unsealed + arrived.seal()) }
                }
            }
        }
        from.delete()
    }

    /**
     * Copies [folder] into [to], tells [arrived], and only then deletes it. With a [seal], what arrives must
     * have it.
     */
    private fun move(
        folder: File,
        to: File,
        seal: String? = null,
        arrived: (KeptCopy) -> Unit,
    ) {
        Files.createDirectories(to.toPath())
        val partial = File(to, "$PARTIAL${folder.name}").also { it.deleteRecursively() }
        try {
            folder.copyRecursively(partial, overwrite = true)
            partial.walkTopDown().forEach { if (it.isFile) it.forceToStorage() else it.forceNames() }
            val kept = KeptCopy(partial)
            kept.madeAtMs = KeptCopy(folder).madeAtMs
            if (kept.whole(read = true) == null || (seal != null && kept.seal() != seal)) {
                throw IOException("Couldn't copy ${folder.name} to $to")
            }
            arrived(kept)
            if (!partial.renameTo(freeName(folder.name, to))) throw IOException("Couldn't name ${folder.name} in $to")
            to.forceNames()
        } finally {
            partial.deleteRecursively()
        }
        folder.deleteRecursively()
    }

    private companion object {
        /** Starts the name of a copy on its way, so a move cut short doesn't look like a copy. */
        const val PARTIAL = "partial-"
    }
}
