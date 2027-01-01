package io.github.theprismsystem.savehalla.core.drive

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.assertEquals

/** A drive image in which one game's save is a file with the text [saved]. */
internal class FakeImage :
    SaveCollector,
    SaveRestorer {
    var saved: String? = "old"
    var refusal: Refusal? = null

    /** Runs when a restore has written. */
    var afterWrite: () -> Unit = {}

    override fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult {
        assertEquals(null, request.state)
        val why = refusal
        val unit = saved
        return when {
            why != null -> CollectResult.Refused(why)
            unit == null -> CollectResult.NoSaves(emptyList())
            else -> collected(unit).also { write(unit, into) }
        }
    }

    private fun collected(unit: String) =
        CollectResult.Collected("a.zip", "hash of $unit", SaveChange.CHANGED, byteArrayOf(9), emptyList())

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
        refusal?.let { return RestoreResult.Refused(it) }
        request.note("${request.collect.saveRoot}/${XboxDriveImage.FILE}")
        saved = read(unit)
        afterWrite()
        return RestoreResult.Restored(byteArrayOf(9))
    }

    companion object {
        private const val ENTRY = "UDATA/4d530064/save"

        fun write(
            text: String,
            into: File,
        ) = FolderUnit.write(listOf(FolderUnit.Entry(ENTRY, text.encodeToByteArray(), 0)), into)

        fun read(unit: File): String =
            ZipFile(unit).use { zip -> zip.getInputStream(zip.getEntry(ENTRY)).use { it.readBytes() }.decodeToString() }
    }
}
