package io.github.theprismsystem.savehalla.core.drive

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import java.io.File
import kotlin.test.assertEquals

/** A drive image in which one game's unit is the text [saved]. */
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
            else -> collected(unit).also { into.writeText(unit) }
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
        saved = unit.readText()
        afterWrite()
        return RestoreResult.Restored(byteArrayOf(9))
    }
}
