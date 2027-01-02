package io.github.theprismsystem.savehalla.core.drive

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import java.io.File
import java.util.zip.ZipFile

/** A drive image in which one game's save is a file with the text [saved]. */
internal class FakeImage :
    SaveCollector,
    SaveRestorer {
    var saved: String? = "old"
    var refusal: Refusal? = null

    /** The state that the last collect was given. */
    var given: String? = null

    /** The files that the last call was told of. */
    var listed: List<String> = emptyList()

    /** Sigil's state for what is here now, when a restore of it stopped partway. */
    var unfinished: String? = null

    /** How a restore ends after it has written. */
    var failure: Refusal? = null

    /** Runs when a restore is about to note what it writes. */
    var beforeNote: () -> Unit = {}

    /** Runs when a restore is about to write. */
    var beforeWrite: () -> Unit = {}

    /** Runs when a restore has written. */
    var afterWrite: () -> Unit = {}

    override fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult {
        given = request.state?.decodeToString()
        listed = request.listing
        val isUnfinished = given != null && given == unfinished
        val why = refusal
        val unit = saved
        return when {
            why != null -> CollectResult.Refused(why)
            unit == null -> CollectResult.NoSaves(emptyList())
            isUnfinished ->
                CollectResult.Collected(
                    "a.zip",
                    hashOf(unit),
                    SaveChange.RESTORE_UNDONE,
                    checkNotNull(request.state),
                )
            else -> collected(unit).also { write(unit, into) }
        }
    }

    private fun collected(unit: String) =
        CollectResult.Collected("a.zip", hashOf(unit), SaveChange.CHANGED, byteArrayOf(9), emptyList())

    override fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ) = emptyList<String>()

    override fun subdirs(layout: String) = emptyList<String>()

    override fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult {
        listed = request.collect.listing
        refusal?.let { return RestoreResult.Refused(it) }
        beforeNote()
        request.note("${request.collect.saveRoot}/${XboxDriveImage.FILE}")
        beforeWrite()
        saved = read(unit)
        afterWrite()
        return failure?.let(RestoreResult::Refused) ?: RestoreResult.Restored(byteArrayOf(9))
    }

    companion object {
        private const val ENTRY = "UDATA/4d530064/save"

        fun hashOf(text: String) = FileHasher.md5(text.byteInputStream())

        fun write(
            text: String,
            into: File,
        ) = FolderUnit.write(listOf(FolderUnit.Entry(ENTRY, text.encodeToByteArray(), 0)), into)

        fun read(unit: File): String =
            ZipFile(unit).use { zip -> zip.getInputStream(zip.getEntry(ENTRY)).use { it.readBytes() }.decodeToString() }
    }
}
