package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.Sigil
import com.nendo.sigil.SigilException
import com.nendo.sigil.SigilFileAccess
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.sync.Redirects
import io.github.theprismsystem.savehalla.files.N64FileAccess
import io.github.theprismsystem.savehalla.files.RedirectedFileAccess
import java.io.File

/** How sigil reaches [request]'s saves: through its redirects when the emulator moved some of them. */
@DeviceOnly
internal fun accessFor(
    request: CollectRequest,
    access: (String) -> SigilFileAccess,
): SigilFileAccess {
    val files =
        if (request.redirects.isEmpty()) {
            access(request.saveRoot)
        } else {
            RedirectedFileAccess(Redirects(request.redirects), access)
        }
    return request.n64?.let { N64FileAccess(it, files) } ?: files
}

/** Sigil's collect, card and profile calls. [access] chooses how sigil reaches each save root. */
@DeviceOnly
class SigilSaveCollector(
    private val access: (saveRoot: String) -> SigilFileAccess,
) : SaveCollector {
    override fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult =
        try {
            val result =
                Sigil.collectTo(
                    into,
                    SigilCodes.game(request),
                    request.layout,
                    request.contentPath,
                    request.saveRoot,
                    request.listing.ifEmpty { null },
                    request.options,
                    request.discIds,
                    request.state,
                    request.claimed,
                    emptyList(),
                    false,
                    request.profile,
                    accessFor(request, access),
                )
            if (result.unitSize == 0L || result.artifact.isEmpty()) {
                into.delete()
                CollectResult.NoSaves(result.unowned, result.state)
            } else {
                CollectResult.Collected(
                    result.artifact,
                    result.contentHash,
                    when {
                        result.restoreAgain -> SaveChange.RESTORE_UNDONE
                        result.changed -> SaveChange.CHANGED
                        else -> SaveChange.UNCHANGED
                    },
                    result.state,
                    result.unowned,
                )
            }
        } catch (e: SigilException) {
            CollectResult.Refused(SigilCodes.refusal(e))
        }

    override fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): List<String> =
        try {
            // The emulator can keep its cards somewhere else than the save root, out of the helper's reach.
            Sigil
                .listCard(cardPath, access(cardPath.substringBeforeLast('/')))
                .entries
                .map { it.ownerId }
                .filter { it.isNotEmpty() }
                .distinct()
        } catch (e: SigilException) {
            // A card that can't be read or is damaged may hold any game's saves. Read as "none", a pull
            // would write over it without a safety copy.
            if (e.code == SigilException.UNSUPPORTED_FORMAT || e.code == SigilException.NOT_FOUND) {
                emptyList()
            } else {
                throw SigilCodes.cardFailure(File(cardPath).name, e.code).apply { initCause(e) }
            }
        }

    override fun isBlankCard(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): Boolean =
        try {
            val card = Sigil.listCard(cardPath, access(cardPath.substringBeforeLast('/')))
            card.entries.isEmpty() && card.corruptCount == 0
        } catch (_: SigilException) {
            false
        }

    override fun subdirs(layout: String): List<String> = Sigil.layoutSubdirs(layout)
}
