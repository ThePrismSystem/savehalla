package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SaveUploader
import io.github.theprismsystem.savehalla.core.romm.NEWEST_LAST
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.romm.SaveUpload
import io.github.theprismsystem.savehalla.core.romm.StateUpload
import java.io.File

/**
 * The saves of RomM 5.5.2, as its `add_save` keeps them. It refuses an upload over a newest save that the device never
 * had. It keeps one row for the same content in a slot, whichever emulator sent it, and moves that row to the top.
 * With `overwrite` it does neither. Of each emulator and file extension it drops the oldest rows above the number to
 * keep.
 */
class RommSlots :
    SaveUploader,
    SaveSource {
    var rows = listOf<RommSave>()
        private set
    private var contents = mapOf<Int, String>()
    private var clock = 0

    /** IDs are never used twice, unless RomM goes back to a backup. */
    private var lastId = 0

    /** The devices that sent or downloaded each row. */
    private var had = mapOf<Int, Set<String>>()

    /** Hears of each new row, and who sent it in which emulator. */
    var onNew: (RommSave) -> Unit = {}

    /** What each device sent, in order, and the uploads RomM refused. */
    val log = mutableListOf<String>()

    /** Run once at the next upload, before RomM sees it. */
    var beforeUpload: suspend () -> Unit = {}

    /** The devices whose labels don't arrive, as of an older version or after a failed request. */
    var withoutLabel = emptySet<String>()

    /** Why RomM won't list its saves, if it won't. */
    var refusal: RommException? = null

    val newest: String? get() = rows.maxWithOrNull(NEWEST_LAST)?.let(::contentOf)

    fun contentOf(save: RommSave) = contents.getValue(save.id)

    private fun tick() = "2026-12-23T10:%02d:%02d".format(++clock / SECONDS, clock % SECONDS)

    private fun put(save: RommSave) {
        rows = rows.filterNot { it.id == save.id } + save
    }

    /** As an older version of SaveHalla made RomM do. */
    fun moveUp(content: String) = put(rows.first { contentOf(it) == content }.copy(updatedAt = tick()))

    fun drop(content: String) {
        rows = rows.filterNot { contentOf(it) == content }
    }

    /** As the player can do by hand. */
    fun delete(which: (RommSave) -> Boolean) {
        rows = rows.filterNot(which)
    }

    /** A backup of RomM as it is now. Running it puts RomM back to that. */
    fun backup(): () -> Unit {
        val (rowsThen, contentsThen, hadThen) = Triple(rows, contents, had)
        val idThen = lastId
        return {
            rows = rowsThen
            contents = contentsThen
            had = hadThen
            lastId = idThen
        }
    }

    private fun prune(upload: SaveUpload) {
        val keep = upload.keep ?: return
        val same =
            rows.filter {
                it.romId == upload.romId &&
                    it.emulator == upload.emulator &&
                    it.fileName.substringAfterLast('.') == upload.fileName.substringAfterLast('.')
            }
        rows = rows - same.sortedWith(NEWEST_LAST).dropLast(keep).toSet()
    }

    override suspend fun uploadSave(upload: SaveUpload): RommSave {
        beforeUpload.also { beforeUpload = {} }()
        val slot = rows.filter { it.romId == upload.romId && it.slot == upload.slot }
        val head = slot.maxWithOrNull(NEWEST_LAST)
        val content = upload.body.readText()
        if (!upload.overwrite && head != null && upload.deviceId !in had[head.id].orEmpty()) {
            log += "${upload.deviceId} refused"
            throw RommException.Conflict("Slot has a newer save since your last sync")
        }
        val same = slot.firstOrNull { it.contentHash == upload.contentHash }?.takeUnless { upload.overwrite }
        log += "${upload.deviceId} ${upload.emulator} $content"
        val stored =
            when {
                same == null ->
                    RommSave(
                        ++lastId,
                        upload.fileName,
                        upload.slot,
                        tick(),
                        upload.contentHash,
                        upload.romId,
                        upload.emulator,
                        upload.deviceId,
                    )
                same.id == head?.id -> same
                else -> same.copy(updatedAt = tick())
            }
        contents = contents + (stored.id to content)
        val from = upload.madeFrom?.takeIf { stored.id > it.newest && upload.deviceId !in withoutLabel }
        val labelled = if (stored.madeFrom == null) stored.copy(madeFrom = from?.id) else stored
        put(labelled)
        have(stored.id, upload.deviceId)
        if (same == null) onNew(labelled)
        prune(upload)
        return labelled
    }

    override suspend fun saves(
        romIds: List<Int>,
        slot: String,
        deviceId: String,
    ): List<RommSave> {
        refusal?.let { throw it }
        return rows.filter { it.romId in romIds && it.slot == slot }
    }

    override suspend fun downloadSave(
        id: Int,
        deviceId: String,
        into: File,
    ) {
        val save = rows.single { it.id == id }
        into.writeText(contentOf(save))
        have(id, deviceId)
    }

    private fun have(
        id: Int,
        deviceId: String,
    ) {
        had = had + (id to had[id].orEmpty() + deviceId)
    }

    override suspend fun uploadState(upload: StateUpload): RommState = error("no states")

    override suspend fun states(romIds: List<Int>) = emptyList<RommState>()

    override suspend fun downloadState(
        id: Int,
        into: File,
    ) = error("no states")

    private companion object {
        const val SECONDS = 60
    }
}
