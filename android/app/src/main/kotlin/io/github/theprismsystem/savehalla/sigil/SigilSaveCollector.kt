package io.github.theprismsystem.savehalla.sigil

import com.nendo.sigil.Sigil
import com.nendo.sigil.SigilException
import com.nendo.sigil.SigilFileAccess
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.sync.Redirects
import io.github.theprismsystem.savehalla.files.RedirectedFileAccess
import java.io.File
import java.io.IOException

/** How sigil reaches [request]'s saves: through its redirects when the emulator moved some of them. */
@DeviceOnly
internal fun accessFor(
    request: CollectRequest,
    access: (String) -> SigilFileAccess,
): SigilFileAccess =
    if (request.redirects.isEmpty()) {
        access(
            request.saveRoot,
        )
    } else {
        RedirectedFileAccess(Redirects(request.redirects), access)
    }

/** Sigil's collect, card and profile calls; [access] picks how sigil reaches each save root. */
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
                    SigilCodes.game(request.game),
                    request.layout,
                    request.contentPath,
                    request.saveRoot,
                    request.listing.ifEmpty { null },
                    request.options,
                    emptyList(),
                    request.state,
                    emptyList(),
                    emptyList(),
                    false,
                    request.profile,
                    accessFor(request, access),
                )
            if (result.unitSize == 0L || result.artifact.isEmpty()) {
                into.delete()
                CollectResult.NoSaves
            } else {
                CollectResult.Collected(
                    result.artifact,
                    result.contentHash,
                    result.identityHash,
                    result.changed,
                    result.state,
                    result.unitSize,
                )
            }
        } catch (e: SigilException) {
            CollectResult.Refused(SigilCodes.name(e.code), e.problem.ifEmpty { null }, e.profiles.map { it.id })
        }

    override fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): List<String> =
        try {
            Sigil
                .listCard(cardPath, access(saveRoot))
                .entries
                .map { it.ownerId }
                .filter { it.isNotEmpty() }
                .distinct()
        } catch (e: SigilException) {
            // A card that can't be read or is damaged may hold any game's saves: read as "none", a pull
            // would write over it without a safety copy, so the run stops instead.
            if (e.code == SigilException.UNSUPPORTED_FORMAT || e.code == SigilException.NOT_FOUND) {
                emptyList()
            } else {
                throw IOException(
                    "Couldn't read the memory card ${File(cardPath).name} (${SigilCodes.name(e.code)})",
                    e,
                )
            }
        }

    override fun profiles(
        layout: String,
        saveRoot: String,
    ): List<String> =
        try {
            Sigil.listProfiles(layout, saveRoot, access(saveRoot)).map { it.id }
        } catch (e: SigilException) {
            if (e.code == SigilException.UNSUPPORTED_FORMAT) emptyList() else throw e
        }

    override fun subdirs(layout: String): List<String> = Sigil.layoutSubdirs(layout)
}
